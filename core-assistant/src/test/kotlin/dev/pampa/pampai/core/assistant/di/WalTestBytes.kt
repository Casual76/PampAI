package dev.pampa.pampai.core.assistant.di

/**
 * I byte dei file di un archivio SQLite in modo WAL, fatti a mano per le prove della guardia del WAL (D-G1 della `.6b2`):
 * l'intestazione del file principale, quella del `-wal`, i frame e la memoria condivisa (`-shm`). Niente righe vere.
 */
internal object WalTestBytes {
  /** La pagina dei file fatti qui. */
  const val PAGE = 4096

  /** Un frame: 24 byte d'intestazione e la pagina. */
  const val FRAME = 24 + PAGE

  /** I 100 byte d'intestazione di un file principale SQLite in modo WAL, con pagine di [PAGE] byte, alla versione [version]. */
  fun mainHeader(version: Int = 15): ByteArray = ByteArray(100).also { head ->
    putBE(head, 60, version)
    "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(head, 0)
    head[16] = (PAGE ushr 8).toByte()
    head[17] = PAGE.toByte()
    head[18] = 2
    head[19] = 2
  }

  /**
   * I 32 byte d'intestazione di un `-wal` col sale [salt1]/[salt2]; con [valid] falso la firma e' a zero (come sul Tab), e
   * SQLite lo butta per intero. Il checksum dell'intestazione e' giusto (piccolo-endian, firma `0x377f0682`).
   */
  fun walHeader(salt1: Int, salt2: Int, valid: Boolean = false): ByteArray = ByteArray(32).also { head ->
    putBE(head, 0, 0x377f0682)
    putBE(head, 4, 3007000)
    putBE(head, 8, PAGE)
    putBE(head, 12, 1)
    putBE(head, 16, salt1)
    putBE(head, 20, salt2)
    var s0 = 0
    var s1 = 0
    for (offset in 0 until 24 step 8) {
      s0 += le(head, offset) + s1
      s1 += le(head, offset + 4) + s0
    }
    putBE(head, 24, s0)
    putBE(head, 28, s1)
    if (!valid) putBE(head, 0, 0)
  }

  /** Un frame per la pagina [page] col sale [salt1]/[salt2] (il checksum del frame non conta per la guardia). */
  fun frame(salt1: Int, salt2: Int, page: Int = 1): ByteArray = ByteArray(FRAME).also { frame ->
    putBE(frame, 0, page)
    putBE(frame, 4, 1)
    putBE(frame, 8, salt1)
    putBE(frame, 12, salt2)
  }

  /**
   * La memoria condivisa come la scrive SQLite (`WalIndexHdr`, due copie da 48 byte, ordine dei byte del telefono), lunga
   * 32 KiB, con [mxFrame] frame. Le varianti rovinate: [sameCopies] falso (la seconda copia diversa), [goodChecksum] falso,
   * [initialized] falso (`isInit` a zero, col checksum rifatto).
   */
  fun shm(mxFrame: Int, sameCopies: Boolean = true, goodChecksum: Boolean = true, initialized: Boolean = true): ByteArray =
    ByteArray(32_768).also { bytes ->
      val head = shmHeader(mxFrame, initialized)
      if (!goodChecksum) head[40] = (head[40].toInt() xor 1).toByte()
      head.copyInto(bytes, 0)
      val second = if (sameCopies) head else shmHeader(mxFrame + 1, initialized)
      second.copyInto(bytes, 48)
    }

  /** I 48 byte di `WalIndexHdr` col checksum dei primi 40. */
  fun shmHeader(mxFrame: Int, initialized: Boolean = true): ByteArray {
    val head = ByteArray(48)
    putLE(head, 0, 3007000)
    head[12] = if (initialized) 1 else 0
    putLE(head, 16, mxFrame)
    var s1 = 0
    var s2 = 0
    for (offset in 0 until 40 step 8) {
      s1 += le(head, offset) + s2
      s2 += le(head, offset + 4) + s1
    }
    putLE(head, 40, s1)
    putLE(head, 44, s2)
    return head
  }

  fun le(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
      ((bytes[offset + 2].toInt() and 0xFF) shl 16) or ((bytes[offset + 3].toInt() and 0xFF) shl 24)

  private fun putLE(bytes: ByteArray, offset: Int, value: Int) {
    for (i in 0 until 4) bytes[offset + i] = (value ushr (8 * i)).toByte()
  }

  private fun putBE(bytes: ByteArray, offset: Int, value: Int) {
    for (i in 0 until 4) bytes[offset + i] = (value ushr (8 * (3 - i))).toByte()
  }
}
