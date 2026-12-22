package dev.pampa.pampai.core.assistant.tools

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le frasi delle tre revisioni, con quello che vogliono dire. Lo strumento non deve capirle tutte: ognuna deve dare **quel risultato o un
 * errore**, mai altro. Le forme che deve capire per forza stanno in [DatesGrammarTest]. Adesso e' lunedi' 21 dicembre 2026, le 9:00.
 */
class DatesPhrasesTest {
  private val now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0)

  private val meant: List<Pair<String, String>> = listOf(
    // Funzionavano gia'.
    "domani alle 18" to "2026-12-22T18:00",
    "alle 18" to "2026-12-21T18:00",
    "alle 7" to "2026-12-22T07:00",
    "lunedi' 8:00" to "2026-12-21T08:00",
    "venerdì 7:15" to "2026-12-25T07:15",
    "2026-12-23 08:30" to "2026-12-23T08:30",
    "2026-12-23T08:30" to "2026-12-23T08:30",
    "2026-12-23T08:30:00" to "2026-12-23T08:30",
    "domani 18" to "2026-12-22T18:00",
    "domani 18.30" to "2026-12-22T18:30",
    "12/09/2027 18:30" to "2027-09-12T18:30",
    "mezzogiorno" to "2026-12-21T12:00",
    // Una data senza ora: il giorno giusto, alle 9.
    "2026-12-23" to "2026-12-23T09:00",
    "2026-12-24" to "2026-12-24T09:00",
    "2026-12-31" to "2026-12-31T09:00",
    "domani" to "2026-12-22T09:00",
    "venerdì" to "2026-12-25T09:00",
    "il 23 dicembre" to "2026-12-23T09:00",
    "12.09.2027" to "2027-09-12T09:00",
    // L'ora detta come si parla.
    "venerdì alle 6 e mezza" to "2026-12-25T06:30",
    "venerdi' alle 6 e mezzo" to "2026-12-25T06:30",
    "venerdì alle 6 di sera" to "2026-12-25T18:00",
    "venerdì alle 6 e mezza di sera" to "2026-12-25T18:30",
    "venerdì alle 18 in punto" to "2026-12-25T18:00",
    "domani alle 7 meno un quarto" to "2026-12-22T06:45",
    "domani alle 8 meno dieci" to "2026-12-22T07:50",
    "domani alle 8 meno un quarto di sera" to "2026-12-22T19:45",
    "domani alle 7 e un quarto" to "2026-12-22T07:15",
    "domani alle 7 e tre quarti" to "2026-12-22T07:45",
    "domani alle 6 e 20" to "2026-12-22T06:20",
    "domani alle sei e venti" to "2026-12-22T06:20",
    "domani alle ventuno" to "2026-12-22T21:00",
    "domani all'una di notte" to "2026-12-22T01:00",
    "domani alle 3 del pomeriggio" to "2026-12-22T15:00",
    "domani mattina alle 11" to "2026-12-22T11:00",
    "domattina alle 7" to "2026-12-22T07:00",
    "domani sera alle 8" to "2026-12-22T20:00",
    "stasera alle 8" to "2026-12-21T20:00",
    "stasera alle 20" to "2026-12-21T20:00",
    "stanotte alle 2" to "2026-12-22T02:00",
    "oggi pomeriggio alle 4 e mezza" to "2026-12-21T16:30",
    "dopodomani a mezzogiorno" to "2026-12-23T12:00",
    "domani a mezzogiorno e mezza" to "2026-12-22T12:30",
    "stasera a mezzanotte" to "2026-12-22T00:00",
    "a mezzanotte" to "2026-12-22T00:00",
    "domani alle 18,30" to "2026-12-22T18:30",
    "domani verso le 18" to "2026-12-22T18:00",
    // La data intera prima dell'ora.
    "12.09.2027 18:30" to "2027-09-12T18:30",
    "12-09-2027 alle 18.30" to "2027-09-12T18:30",
    "12/9/27 alle 8" to "2027-09-12T08:00",
    "2026-12-23 (mer) 18:30" to "2026-12-23T18:30",
    "2026-12-23 alle 6 e mezza di sera" to "2026-12-23T18:30",
    "23 dicembre alle 18" to "2026-12-23T18:00",
    "mercoledì 23 dicembre 2026 alle ore 18:30" to "2026-12-23T18:30",
    "2 gennaio alle 15" to "2027-01-02T15:00",
    "il primo gennaio alle 10" to "2027-01-01T10:00",
    "23/12 alle 18" to "2026-12-23T18:00",
    "il 23.12 alle 18" to "2026-12-23T18:00",
    "il 23 alle 18" to "2026-12-23T18:00",
    "venerdì 25 alle 18" to "2026-12-25T18:00",
    "alle 18 di venerdì" to "2026-12-25T18:00",
    "alle 18:30 del 23 dicembre" to "2026-12-23T18:30",
    "venerdì prossimo alle 9" to "2026-12-25T09:00",
    // Dalla revisione indipendente: quelle che andavano gia' bene e quelle che sbagliavano in silenzio.
    "il 3 alle 7" to "2027-01-03T07:00",
    "alle 12 e 30 di notte" to "2026-12-22T00:30",
    "domani alle 8 meno 10" to "2026-12-22T07:50",
    "lunedì prossimo" to "2026-12-28T09:00",
    "venerdì prossimo" to "2026-12-25T09:00",
    "domani alle 12 am" to "2026-12-22T00:00",
    "domani alle 12:30 am" to "2026-12-22T00:30",
    "mercoledì 23.12" to "2026-12-23T09:00",
    "lunedì 21.12" to "2026-12-21T09:00",
    "venerdì 25.12" to "2026-12-25T09:00",
    "8.05 del 12.09" to "2027-09-12T08:05",
    // Le frasi nuove, scelte per provare a romperlo.
    "domani alle 12 pm" to "2026-12-22T12:00",
    "domani alle 11 am" to "2026-12-22T11:00",
    "domani mattina alle 9 am" to "2026-12-22T09:00",
    "domani alle 6 e mezza pm" to "2026-12-22T18:30",
    "domani alle 9 p.m." to "2026-12-22T21:00",
    "domani alle 8.05" to "2026-12-22T08:05",
    "mercoledì alle 8.05" to "2026-12-23T08:05",
    "mercoledì 8.05" to "2026-12-23T08:05",
    "venerdì 7.10" to "2026-12-25T07:10",
    "domani 22.12" to "2026-12-22T09:00",
    "domani 10.12" to "2026-12-22T10:12",
    "mercoledì 23.12 alle 8.05" to "2026-12-23T08:05",
    "alle 8.05 di mercoledì 23.12" to "2026-12-23T08:05",
    "il 10.12 alle 9" to "2027-12-10T09:00",
    "mercoledì 30.12" to "2026-12-30T09:00",
    "12.09 18.30" to "2027-09-12T18:30",
    "l'8 alle 18" to "2027-01-08T18:00",
    "l'11 gennaio alle 9" to "2027-01-11T09:00",
    "l'1 alle 8" to "2027-01-01T08:00",
    "alle 8 dell'1" to "2027-01-01T08:00",
    "entro le 18" to "2026-12-21T18:00",
    "per le 10 di domani" to "2026-12-22T10:00",
    "domani all'una e mezza di notte" to "2026-12-22T01:30",
    "verso l'1 di notte" to "2026-12-22T01:00",
    "domani all'una del pomeriggio" to "2026-12-22T13:00",
    "domani alle 01:00" to "2026-12-22T01:00",
    "domani alle 18:30:59" to "2026-12-22T18:30",
    "dopo domani alle 7" to "2026-12-23T07:00",
    "domani alle 7 del pomeriggio" to "2026-12-22T19:00",
    "domani alle ore 9 e 5" to "2026-12-22T09:05",
    "29/2 alle 9" to "2028-02-29T09:00",
    "il 31 alle 9" to "2026-12-31T09:00",
    "giovedì 24 dicembre alle dieci meno un quarto" to "2026-12-24T09:45",
    // Seconda revisione.
    "il 1° marzo alle 10" to "2027-03-01T10:00", "l'8 marzo alle 14:30" to "2027-03-08T14:30", "15 mar alle 9:15" to "2027-03-15T09:15", "23 dic. 2026 alle 16" to "2026-12-23T16:00",
    "il giorno 25 alle 20" to "2026-12-25T20:00", "alle 18 del giorno 25" to "2026-12-25T18:00", "entro il 30 dicembre" to "2026-12-30T09:00", "per il 2 gennaio alle 11" to "2027-01-02T11:00",
    "verso le 19:15" to "2026-12-21T19:15", "alle 18 precise" to "2026-12-21T18:00", "domani alle 9h05" to "2026-12-22T09:05", "domani alle 16h45" to "2026-12-22T16:45", "stamattina alle 10" to "2026-12-21T10:00",
    "stamane alle 11 e mezza" to "2026-12-21T11:30", "oggi pomeriggio alle 5" to "2026-12-21T17:00", "stanotte alle 23" to "2026-12-21T23:00", "stanotte alle 1" to "2026-12-22T01:00",
    "domani sera a mezzanotte" to "2026-12-23T00:00", "domani a mezzogiorno meno dieci" to "2026-12-22T11:50", "domani a mezzogiorno meno un quarto" to "2026-12-22T11:45", "domani alle 20:00 di sera" to "2026-12-22T20:00",
    "domani alle 08:15 di mattina" to "2026-12-22T08:15", "domani alle 00:15" to "2026-12-22T00:15", "domani alle 12:30 pm" to "2026-12-22T12:30", "domani all'una meno un quarto del pomeriggio" to "2026-12-22T12:45",
    "domani all'una meno un quarto di notte" to "2026-12-22T00:45", "domani alle ventitré e un quarto" to "2026-12-22T23:15", "lunedì prossimo alle 8 e venti" to "2026-12-28T08:20",
    "questo giovedì alle 19 meno dieci" to "2026-12-24T18:50", "mercoledì scorso alle 15" to "2026-12-16T15:00", "l'altro ieri alle 10" to "2026-12-19T10:00", "ieri alle 21" to "2026-12-20T21:00",
    "alle 15 del 23/12" to "2026-12-23T15:00", "alle 7.30 del 15/01/2027" to "2027-01-15T07:30", "il 15.05 alle 10.05" to "2027-05-15T10:05", "ore 10.05 del 23.12" to "2026-12-23T10:05", "10.05 di domani" to "2026-12-22T10:05",
    "entro le 10.05" to "2026-12-21T10:05", "verso le 8.05" to "2026-12-22T08:05", "domani ore 8.05" to "2026-12-22T08:05", "sabato 26" to "2026-12-26T09:00", "per l'8" to "2027-01-08T09:00",
    "domani alle 10 meno 5 minuti" to "2026-12-22T09:55", "domani alle 18 circa" to "2026-12-22T18:00", "circa alle 14 di venerdì" to "2026-12-25T14:00", "mercoledì 23" to "2026-12-23T09:00", "martedì 22" to "2026-12-22T09:00",
    "domani alle 10.05" to "2026-12-22T10:05", "oggi alle 8.05" to "2026-12-21T08:05",
    // Terza revisione.
    "il 1° aprile alle 9:30" to "2027-04-01T09:30", "l'11 febbraio alle 16:45" to "2027-02-11T16:45", "14 feb. alle 20:15" to "2027-02-14T20:15", "10 sett. alle 8:30" to "2027-09-10T08:30", "3 di maggio alle 13" to "2027-05-03T13:00",
    "il giorno 28 alle 17:15" to "2026-12-28T17:15", "alle 11:45 del giorno 29" to "2026-12-29T11:45", "entro il 4 gennaio alle 12" to "2027-01-04T12:00", "per il 15 febbraio alle 15:30" to "2027-02-15T15:30",
    "verso le 20:45 di sabato" to "2026-12-26T20:45", "alle 8 precise di domani" to "2026-12-22T08:00", "alle 14 esatte di giovedì" to "2026-12-24T14:00", "domani alle 14h20" to "2026-12-22T14:20", "domani h 13:15" to "2026-12-22T13:15",
    "stamani alle 10:30" to "2026-12-21T10:30", "domattina alle 8 e 10" to "2026-12-22T08:10", "domani nel pomeriggio alle 4" to "2026-12-22T16:00", "domani in serata alle 9" to "2026-12-22T21:00",
    "domani in mattinata alle 10:15" to "2026-12-22T10:15", "stanotte alle 00:45" to "2026-12-22T00:45", "venerdì sera a mezzanotte" to "2026-12-26T00:00", "oggi a mezzogiorno e un quarto" to "2026-12-21T12:15",
    "domani a mezzogiorno e mezzo" to "2026-12-22T12:30", "domani alle 7.45 a.m." to "2026-12-22T07:45", "domani alle 3.15 p.m." to "2026-12-22T15:15", "domani all'una meno dieci del pomeriggio" to "2026-12-22T12:50",
    "domani all'una e venti di notte" to "2026-12-22T01:20", "domani alle ventidue e mezza" to "2026-12-22T22:30", "domani alle nove meno venti" to "2026-12-22T08:40", "domani alle quattro del pomeriggio" to "2026-12-22T16:00",
    "alle cinque e un quarto di sera" to "2026-12-21T17:15", "alle due meno cinque del pomeriggio" to "2026-12-21T13:55", "questo sabato alle 10 e un quarto" to "2026-12-26T10:15", "giovedì scorso alle 17" to "2026-12-17T17:00",
    "martedì passato alle 12" to "2026-12-15T12:00", "dopodomani alle 21:15" to "2026-12-23T21:15", "alle 16:45 del 28/12/2026" to "2026-12-28T16:45", "14-02-2027 alle 19,45" to "2027-02-14T19:45", "28/12/26 alle 15:45" to "2026-12-28T15:45",
    "2027-02-14 20:00" to "2027-02-14T20:00", "ore 14.30 del 10.02" to "2027-02-10T14:30", "28.12 alle 11:30" to "2026-12-28T11:30", "domenica 27 alle 11" to "2026-12-27T11:00", "domani alle 17 e 5 minuti" to "2026-12-22T17:05",
    "alle 18 di martedì 22" to "2026-12-22T18:00", "alle 15 di mercoledì 23" to "2026-12-23T15:00", "alle 10 di venerdì 8" to "2027-01-08T10:00", "18:30 di martedì 22" to "2026-12-22T18:30", "ore 10 di mercoledì 23" to "2026-12-23T10:00",
    "alle 9 di lunedì 11" to "2027-01-11T09:00", "martedì 22 alle 18" to "2026-12-22T18:00", "alle 18 di lunedì 28" to "2026-12-28T18:00", "mercoledì 23 sera alle 8" to "2026-12-23T20:00", "venerdì 25 mattina alle 10" to "2026-12-25T10:00",
    "martedì 22 pomeriggio alle 4" to "2026-12-22T16:00", "il primo alle 10" to "2027-01-01T10:00", "domani nella serata alle 9" to "2026-12-22T21:00", "domani alle 8 e 1 minuto" to "2026-12-22T08:01",
    "domani 10.05" to "2026-12-22T10:05", "8.05 di domani" to "2026-12-22T08:05", "8.05 pm di sabato" to "2026-12-26T20:05", "10.05 am di lunedì" to "2026-12-21T10:05", "8.05 di sabato" to "2026-12-26T08:05",
    "25 aprile 1945" to "1945-04-25T09:00", "15/03/1990" to "1990-03-15T09:00", "2020-02-29" to "2020-02-29T09:00", "giovedì prossimo" to "2026-12-24T09:00", "sabato scorso" to "2026-12-19T09:00",
    "entro il 15 gennaio" to "2027-01-15T09:00", "14.02" to "2027-02-14T09:00", "il giorno 28" to "2026-12-28T09:00", "venerdì 8" to "2027-01-08T09:00", "venerdì 8 gennaio" to "2027-01-08T09:00",
    "mercoledì 23 dicembre 2026 alle 18:30" to "2026-12-23T18:30", "dal 5 gennaio" to "2027-01-05T09:00", "2026-12-23 (mer)" to "2026-12-23T09:00",
  )

  /** Non dicono un giorno e un'ora certi, o si contraddicono: sempre un errore. */
  private val refused: List<String> = listOf(
    "", "boh", "presto", "domani presto", "domani alle boh", "domani alle", "alle 25", "domani alle 18:75",
    "domani sera", "venerdì sera", "domani alle 12 di sera", "domani alle 18 di mattina", "domani all'una meno un quarto",
    "dopo le 18", "domani dalle 18 alle 19", "domani alle 18 e alle 19", "lunedì e mercoledì alle 8", "domani e dopodomani alle 8",
    "fra due ore", "fra 2 giorni alle 18", "lunedì 23 dicembre alle 18", "domani 25 dicembre alle 18", "il 31 febbraio alle 8",
    "venerdì 25/13 alle 8", "2026-12-23T08:30:00Z", "domani alle 18:30 e mezza",
    // Dalla revisione indipendente.
    "dopodomani mattina", "tra un quarto d'ora", "stasera", "verso l'1", "entro l'1", "per l'1", "circa l'1", "in 10", "per 10", "entro 10",
    "domani alle 11 del pomeriggio", "domani alle 18:30:99", "domani all'una", "domani alle 1",
    // Le frasi nuove, scelte per provare a romperlo.
    "venerdì 7.05", "venerdì 15.01", "12.10", "8.05 12.09", "domani all'una e mezza", "domani per 10", "verso 10", "domani alle 13 am", "domani alle 13 di mattina",
    "domani alle 8 del pomeriggio", "mezzogiorno di sera", "in 10 minuti", "tra 10", "entro 2 ore", "domani tra le 8 e le 9", "domani alle 8 o alle 9", "domani non alle 8",
    "ogni lunedì alle 8", "il 32 alle 8", "31.11 alle 8", "domani alle 7 e 75", "martedì 23.12 alle 8", "la settimana prossima", "a fine mese", "30 febbraio", "domani alle 8 alle 9",
    // Seconda revisione: date impossibili, intervalli, e una data col punto accanto a una parte del giorno.
    "il 29 febbraio 2027", "il 31 febbraio", "il 30 febbraio", "venerdì 31 febbraio", "venerdì 29 febbraio 2027", "dal 5 al 10", "dal 2 al 6 gennaio", "dal 2 al 6", "dopo le 19", "prima delle 18", "prima di mezzogiorno",
    "tra mezz'ora", "fra un'ora", "entro 15 minuti", "domani a mezzanotte meno cinque", "domani alle 6 di notte", "domani alle 14 di sera", "domani alle 0:15 pm", "domani alle 24:00", "domani alle 18 e 60", "stasera alle 2",
    "domani 22.12 sera", "domani sera 22.12", "domani 22.12 di sera", "mercoledì 23.12 sera", "mercoledì 23.12 di notte", "lunedì 21.12 sera", "lunedì 21.12 di notte", "mercoledì 09.12 mattina", "22.12 sera", "stasera 21.12",
    "venerdì 15.01 mattina", "il 23.12 sera", "martedì 22.12 mattina", "domani 10.12", "2026-12-23 (gio)", "la prossima settimana di lunedì", "fra due lunedì", "metà gennaio", "13/13", "32.1.2027",
    // Terza revisione: G3-1, G3-2, G3-3 e le frasi vaghe.
    "martedì 22 sera", "mercoledì 23 sera", "lunedì 21 sera", "lunedì 21 di notte", "mercoledì 23 di notte", "venerdì 8 mattina", "sabato 9 mattina", "venerdì 15 pomeriggio", "giovedì 7 pomeriggio", "domenica 17 sera",
    "lunedì 11 mattina", "mercoledì 6 pomeriggio", "venerdì 25 sera", "martedì 22 mattina", "8.05 pm", "8.05 am", "10.05 di mattina", "8.05 di sera", "2–6 gennaio", "2 - 6 gennaio", "5 - 10 gennaio", "5-10 gennaio", "10–15 febbraio",
    "23 - 25 dicembre", "5/1 - 10/1", "2027-01-05 2027-01-10", "da lunedì a venerdì", "tra lunedì e mercoledì", "il 31 aprile", "31 giugno", "30/02/2027", "2027-04-31", "31 settembre", "lunedì 22 dicembre", "sabato 25 dicembre",
    "domani 23 dicembre", "ieri 21 dicembre", "dopodomani 22 dicembre", "domani a pranzo", "domani a cena", "il mese prossimo", "fra una settimana", "tra 45 minuti", "dalle 9 alle 10", "dopo le 20", "prima delle 9",
    "ogni martedì alle 18", "tutti i giorni alle 8", "oggi o domani", "non lunedì", "tutti i lunedì", "domani alle 12 meno dieci di notte", "domani alle 10 meno 70", "ieri sera", "l'altro ieri mattina", "stamattina", "domattina",
    "8", "7", "alle", "+8", "venerdì +8", "venerdì -8", "fra due ore",
    // Mezzanotte di un giorno: l'inizio o la fine?
    "domani a mezzanotte", "venerdì, mezzanotte", "oggi a mezzanotte",
  )

  private fun read(phrase: String): LocalDateTime? = Dates.moment(phrase, now.toLocalDate())?.let { Dates.resolve(it, now) }

  @Test fun everyPhraseIsRightOrAnError() {
    val got = meant.associate { (phrase, _) -> phrase to read(phrase) }
    assertEquals("capite male", emptyList<String>(), meant.filter { (phrase, at) -> got[phrase] != null && got[phrase] != LocalDateTime.parse(at) }.map { (phrase, at) -> "«$phrase» = ${got[phrase]}, non $at" })
    println("frasi delle revisioni: ${got.size} con un senso, ${got.count { it.value != null }} lette, le altre chieste di nuovo; ${refused.size} sempre errori")
    // Quelle che un modello scrive davvero restano lette.
    for (phrase in listOf("domani alle 18", "alle 18", "2026-12-23 08:30", "2026-12-23T08:30:00", "2026-12-23", "venerdì alle 6 e mezza", "12/09/2027 18:30", "23 dicembre alle 18", "martedì 22 alle 18")) assertTrue(phrase, got[phrase] != null)
  }

  @Test fun doubtIsAnErrorNeverAnInventedTime() {
    assertEquals("inventate", emptyList<String>(), refused.mapNotNull { phrase -> read(phrase)?.let { "«$phrase» = $it" } })
  }

  /** Gli strumenti che vogliono solo il giorno: la stessa lettura, senza un'altra strada. */
  @Test fun daysForSearchesAreNeverAnotherDay() {
    val today = now.toLocalDate()
    assertEquals(emptyList<String>(), meant.filter { (_, at) -> LocalDateTime.parse(at).hour != 0 }.mapNotNull { (phrase, at) ->
      Dates.parse(phrase, today)?.takeIf { it != LocalDate.parse(at.take(10)) }?.let { "«$phrase» = $it, non $at" }
    })
    assertEquals(emptyList<String>(), refused.mapNotNull { phrase -> Dates.parse(phrase, today)?.let { "«$phrase» = $it" } })
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("mercoledì alle 8.05", today))
  }

  /** Un giorno scritto senza l'ora vale lo stesso qualunque sia il numero: 23 e 31 non sono ore. */
  @Test fun everyDayOfTheYearKeepsItsDate() {
    var day = LocalDate.of(2027, 1, 1)
    while (day.year == 2027) {
      assertEquals(day.atTime(9, 0), read(day.toString()))
      assertEquals(day.atTime(18, 30), read("%02d.%02d.%d 18:30".format(day.dayOfMonth, day.monthValue, day.year)))
      day = day.plusDays(1)
    }
  }
}
