package no.nav.statistikkapi.hendelser

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.*
import com.github.navikt.tbd_libs.rapids_and_rivers.test_support.TestRapid
import no.nav.statistikkapi.*
import no.nav.statistikkapi.db.TestDatabase
import no.nav.statistikkapi.db.TestRepository
import no.nav.statistikkapi.kandidatutfall.Utfall
import no.nav.statistikkapi.stillinger.Stillingskategori
import org.junit.After
import org.junit.BeforeClass
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.*

class SendtTilArbeidsgiverTest {

    companion object {
        private val database = TestDatabase()
        private val rapid: TestRapid = TestRapid()
        private val testRepository = TestRepository(database.dataSource)

        @BeforeClass
        @JvmStatic
        fun beforeClass() {
            start(database = database, rapid = rapid, port = randomPort())
        }
    }

    @After
    fun afterEach() {
        testRepository.slettAlleUtfall()
        testRepository.slettAlleStillinger()
        rapid.reset()
    }

    @Test
    fun `mottak av kandidatutfall skal være idempotent`() {
        val tidspunkt = nowOslo()
        rapid.sendTestMessage(melding(tidspunkt))
        rapid.sendTestMessage(melding(tidspunkt))

        val utfall = testRepository.hentUtfall()
        assertThat(utfall).size().isEqualTo(2)
    }

    @Test
    fun `En melding skal ikke lagres dersom utfall er lik som på siste melding for samme kandidat og kandidatliste`() {
        val enMelding = melding(nowOslo().minusHours(2))
        val enLikMeldingMenMedSenereTidspunkt = melding(nowOslo())

        rapid.sendTestMessage(enMelding)
        assertThat(testRepository.hentUtfall()).hasSize(2)

        rapid.sendTestMessage(enLikMeldingMenMedSenereTidspunkt)
        assertThat(testRepository.hentUtfall()).hasSize(2)
    }

    @Test
    fun `Kan opprette kandidatutfall av DelCvMedArbeidsgiver-melding`() {
        rapid.sendTestMessage(melding())

        val utfallFraDb = testRepository.hentUtfall()
        val stillingFraDb = testRepository.hentStilling()
        assertThat(utfallFraDb).hasSize(2)
        assertThat(stillingFraDb).hasSize(1)
        utfallFraDb.find { u -> u.aktorId == "2452127907551" }!!.apply {
            assertThat(alder).isEqualTo(51)
            assertThat(hullICv!!).isFalse()
            assertThat(innsatsbehov).isEqualTo("SITUASJONSBESTEMT_INNSATS")
            assertThat(hovedmål).isEqualTo("BEHOLDEA")
        }
        utfallFraDb.find { it.aktorId == "2452127907123" }!!.apply {
            assertThat(alder).isEqualTo(24)
            assertThat(hullICv!!).isTrue()
            assertThat(innsatsbehov).isEqualTo("VARIG_TILPASSET_INNSATS")
            assertThat(hovedmål).isEqualTo("SKAFFERA")

        }
        utfallFraDb.forEach {
            assertThat(it.stillingsId).isEqualTo(UUID.fromString("b5919e46-9882-4b3c-8089-53ad02f26023"))
            assertThat(it.kandidatlisteId).isEqualTo(UUID.fromString("d5b5b4c1-0375-4719-9038-ab31fe27fb40"))
            assertThat(it.navIdent).isEqualTo("Z994633")
            assertThat(it.navKontor).isEqualTo("0313")
            assertThat(it.tidspunkt).isEqualTo(LocalDateTime.of(2023, 2, 9, 9, 45, 53, 649_000_000))
            assertThat(it.utfall).isEqualTo(Utfall.PRESENTERT)
            assertThat(it.synligKandidat).isNotNull().isTrue()
            assertThat(it.rekrutteringstreffId).isNull()
        }

        stillingFraDb[0].apply {
            assertThat(uuid).isEqualTo("b5919e46-9882-4b3c-8089-53ad02f26023")
            assertThat(stillingskategori).isEqualTo(Stillingskategori.STILLING)
        }
    }

    @Test
    fun `Kan opprette kandidatutfall av DelCvMedArbeidsgiver-melding også når den inneholder tilretteleggingsbehov som er deprecated`() {
        rapid.sendTestMessage(meldingMedTilretteleggingsbehovSomErDeprecated())

        val utfallFraDb = testRepository.hentUtfall()
        val stillingFraDb = testRepository.hentStilling()
        assertThat(utfallFraDb).hasSize(2)
        assertThat(stillingFraDb).hasSize(1)
        utfallFraDb.find { u -> u.aktorId == "2452127907551" }!!.apply {
            assertThat(alder).isEqualTo(51)
            assertThat(hullICv!!).isFalse()
            assertThat(innsatsbehov).isEqualTo("SITUASJONSBESTEMT_INNSATS")
            assertThat(hovedmål).isEqualTo("BEHOLDEA")
        }
        utfallFraDb.find { it.aktorId == "2452127907123" }!!.apply {
            assertThat(alder).isEqualTo(24)
            assertThat(hullICv!!).isTrue()
            assertThat(innsatsbehov).isEqualTo("VARIG_TILPASSET_INNSATS")
            assertThat(hovedmål).isEqualTo("SKAFFERA")

        }
        utfallFraDb.forEach {
            assertThat(it.stillingsId).isEqualTo(UUID.fromString("b5919e46-9882-4b3c-8089-53ad02f26023"))
            assertThat(it.kandidatlisteId).isEqualTo(UUID.fromString("d5b5b4c1-0375-4719-9038-ab31fe27fb40"))
            assertThat(it.navIdent).isEqualTo("Z994633")
            assertThat(it.navKontor).isEqualTo("0313")
            assertThat(it.tidspunkt).isEqualTo(LocalDateTime.of(2023, 2, 9, 9, 45, 53, 649_000_000))
            assertThat(it.utfall).isEqualTo(Utfall.PRESENTERT)
            assertThat(it.synligKandidat).isNotNull().isTrue()
        }

        stillingFraDb[0].apply {
            assertThat(uuid).isEqualTo("b5919e46-9882-4b3c-8089-53ad02f26023")
            assertThat(stillingskategori).isEqualTo(Stillingskategori.STILLING)
        }
    }

    @Test
    fun `Kan opprette kandidatutfall av DelCvMedArbeidsgiver-melding med stilllingskategori null`() {
        rapid.sendTestMessage(meldingUtenStillingskategori)

        val utfallFraDb = testRepository.hentUtfall()
        val stillingFraDb = testRepository.hentStilling()
        assertThat(utfallFraDb).hasSize(2)
        assertThat(stillingFraDb).hasSize(1)
        assertThat(stillingFraDb[0].stillingskategori).isEqualTo(Stillingskategori.STILLING)
    }

    @Test
    fun `Stopper konsumering og lagrer ingenting når melding mangler påkrevd felt`() {
        val meldingUtenUtførtAvNavKontorKode = melding().replace("\"utførtAvNavKontorKode\": \"0313\",", "")

        assertFailure { rapid.sendTestMessage(meldingUtenUtførtAvNavKontorKode) }
            .isInstanceOf<IllegalStateException>()

        assertThat(testRepository.hentUtfall()).hasSize(0)
        assertThat(testRepository.hentStilling()).hasSize(0)
        assertThat(rapid.inspektør.size).isEqualTo(0)
    }

    @Test
    fun `Behandler melding uten arbeidsgivers e-postadresser`() {
        val meldingUtenEpostadresser = melding().replace(
            Regex("""\s*"arbeidsgiversEpostadresser": \[[^\]]*],"""),
            ""
        )
        assertThat(meldingUtenEpostadresser).doesNotContain("arbeidsgiversEpostadresser")

        rapid.sendTestMessage(meldingUtenEpostadresser)

        assertThat(testRepository.hentUtfall()).hasSize(2)
        assertThat(rapid.inspektør.size).isEqualTo(2)
        repeat(rapid.inspektør.size) { indeks ->
            assertThat(rapid.inspektør.message(indeks)["@slutt_av_hendelseskjede"].booleanValue()).isTrue()
        }
    }

    @Test
    fun `Behandler melding uten organisasjonsnummer`() {
        val meldingUtenOrganisasjonsnummer = melding().replace("\"organisasjonsnummer\": \"312113341\",", "")
        assertThat(meldingUtenOrganisasjonsnummer).doesNotContain("organisasjonsnummer")

        rapid.sendTestMessage(meldingUtenOrganisasjonsnummer)

        assertThat(testRepository.hentUtfall()).hasSize(2)
        assertThat(rapid.inspektør.size).isEqualTo(2)
        repeat(rapid.inspektør.size) { indeks ->
            assertThat(rapid.inspektør.message(indeks)["@slutt_av_hendelseskjede"].booleanValue()).isTrue()
        }
    }

    @Test
    fun `Behandler melding med organisasjonsnummer som ikke er tekst`() {
        val meldingMedFeilType = melding()
            .replace("\"organisasjonsnummer\": \"312113341\",", "\"organisasjonsnummer\": {\"nummer\": \"312113341\"},")
        assertThat(meldingMedFeilType).doesNotContain("\"organisasjonsnummer\": \"312113341\"")

        rapid.sendTestMessage(meldingMedFeilType)

        assertThat(testRepository.hentUtfall()).hasSize(2)
        assertThat(rapid.inspektør.size).isEqualTo(2)
        repeat(rapid.inspektør.size) { indeks ->
            assertThat(rapid.inspektør.message(indeks)["@slutt_av_hendelseskjede"].booleanValue()).isTrue()
        }
    }

    @Test
    fun `Behandler melding med arbeidsgivers e-postadresse som ikke er tekst`() {
        val meldingMedFeilType = melding()
            .replace("\"hei@arbeidsgiversdomene.no\",", "{\"epost\": \"hei@arbeidsgiversdomene.no\"},")
        assertThat(meldingMedFeilType).doesNotContain("\"hei@arbeidsgiversdomene.no\",")

        rapid.sendTestMessage(meldingMedFeilType)

        assertThat(testRepository.hentUtfall()).hasSize(2)
        assertThat(rapid.inspektør.size).isEqualTo(2)
        repeat(rapid.inspektør.size) { indeks ->
            assertThat(rapid.inspektør.message(indeks)["@slutt_av_hendelseskjede"].booleanValue()).isTrue()
        }
    }

    @Test
    fun `Stopper konsumering når kandidater ikke er et JSON-objekt`() {
        assertFailure { rapid.sendTestMessage(melding(kandidater = "[]")) }
            .isInstanceOf<IllegalStateException>()

        assertThat(testRepository.hentUtfall()).hasSize(0)
    }

    @Test
    fun `Stopper konsumering når kandidat mangler eller har feil type på obligatoriske felt`() {
        listOf(
            kandidater().replace("\"harHullICv\": false,", ""),
            kandidater().replace("\"alder\": 51", "\"alder\": \"51\""),
            kandidater().replace("\"innsatsbehov\": \"SITUASJONSBESTEMT_INNSATS\",", "")
        ).forEach { kandidater ->
            assertFailure { rapid.sendTestMessage(melding(kandidater = kandidater)) }
                .isInstanceOf<IllegalStateException>()

            assertThat(testRepository.hentUtfall()).hasSize(0)
            rapid.reset()
        }
    }

    @Test
    fun `Behandler melding med null som slutt av hendelseskjede`() {
        rapid.sendTestMessage(meldingMedSluttAvHendelseskjede("null"))

        assertThat(testRepository.hentUtfall()).hasSize(2)
    }

    @Test
    fun `Behandler melding med eksplisitt usann slutt av hendelseskjede`() {
        rapid.sendTestMessage(meldingMedSluttAvHendelseskjede("false"))

        assertThat(testRepository.hentUtfall()).hasSize(2)
    }

    @Test
    fun `Avviser melding med sann slutt av hendelseskjede`() {
        rapid.sendTestMessage(meldingMedSluttAvHendelseskjede("true"))

        assertThat(testRepository.hentUtfall()).hasSize(0)
    }

    private fun melding(
        tidspunkt: ZonedDateTime = ZonedDateTime.parse("2023-02-09T09:45:53.649+01:00")
            .withZoneSameInstant(ZoneId.of("Europe/Oslo")),
        kandidater: String = kandidater(),
    ): String {
        return """
        {
          "stillingstittel": "En fantastisk stilling",
          "organisasjonsnummer": "312113341",
          "kandidatlisteId": "d5b5b4c1-0375-4719-9038-ab31fe27fb40",
          "tidspunkt": "$tidspunkt",
          "stillingsId": "b5919e46-9882-4b3c-8089-53ad02f26023",
          "utførtAvNavIdent": "Z994633",
          "utførtAvNavKontorKode": "0313",
          "utførtAvVeilederFornavn": "F_Z994633",
          "utførtAvVeilederEtternavn": "E_Z994633",
          "arbeidsgiversEpostadresser": [
            "hei@arbeidsgiversdomene.no",
            "enansatt@trygdeetaten.no"
          ],
          "kandidater": $kandidater,
          "@event_name": "kandidat_v2.DelCvMedArbeidsgiver",
          "@id": "74b0b8dd-315f-406f-9979-e0bec5bcc5b6",
          "@opprettet": "2023-02-09T09:46:01.027221527",
          "system_read_count": 0,
          "system_participating_services": [
            {
              "id": "6f52c0ce-0b66-4ee6-981b-3952113d225a",
              "time": "2023-02-09T09:46:00.879931755",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-675cfbd5fb-5r8dn",
              "image": "erere"
            },
            {
              "id": "74b0b8dd-315f-406f-9979-e0bec5bcc5b6",
              "time": "2023-02-09T09:46:01.027221527",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-675cfbd5fb-5r8dn",
              "image": "fdgsgsg"
            }
          ],
          "stillingsinfo": {
            "stillingsinfoid": "d55c3510-d263-42da-8785-3c92d3eb8732",
            "stillingsid": "b5919e46-9882-4b3c-8089-53ad02f26023",
            "eier": null,
            "notat": null,
            "stillingskategori": "STILLING"
          },
          "stilling": {
            "stillingstittel": "En fantastisk stilling"
          },
          "@forårsaket_av": {
            "id": "6f52c0ce-0b66-4ee6-981b-3952113d225a",
            "opprettet": "2023-02-09T09:46:00.879931755",
            "event_name": "kandidat_v2.DelCvMedArbeidsgiver"
          }
        }
    """.trimIndent()
    }

    private fun kandidater() = """
        {
          "2452127907551": {
            "harHullICv": false,
            "alder": 51,
            "tilretteleggingsbehov": [],
            "innsatsbehov": "SITUASJONSBESTEMT_INNSATS",
            "hovedmål": "BEHOLDEA"
          },
          "2452127907123": {
            "harHullICv": true,
            "alder": 24,
            "innsatsbehov": "VARIG_TILPASSET_INNSATS",
            "hovedmål": "SKAFFERA"
          }
        }
    """.trimIndent()

    private fun meldingMedSluttAvHendelseskjede(verdi: String) =
        melding().replace(
            "\"@event_name\":",
            "\"@slutt_av_hendelseskjede\": $verdi,\n\"@event_name\":"
        )

    private fun meldingMedTilretteleggingsbehovSomErDeprecated(tidspunkt: ZonedDateTime = ZonedDateTime.parse("2023-02-09T09:45:53.649+01:00").withZoneSameInstant(ZoneId.of("Europe/Oslo"))) = """
        {
          "stillingstittel": "En fantastisk stilling",
          "organisasjonsnummer": "312113341",
          "kandidatlisteId": "d5b5b4c1-0375-4719-9038-ab31fe27fb40",
          "tidspunkt": "$tidspunkt",
          "stillingsId": "b5919e46-9882-4b3c-8089-53ad02f26023",
          "utførtAvNavIdent": "Z994633",
          "utførtAvNavKontorKode": "0313",
          "utførtAvVeilederFornavn": "F_Z994633",
          "utførtAvVeilederEtternavn": "E_Z994633",
          "arbeidsgiversEpostadresser": [
            "hei@arbeidsgiversdomene.no",
            "enansatt@trygdeetaten.no"
          ],
          "kandidater": {
            "2452127907551": {
              "harHullICv": false,
              "alder": 51,
              "tilretteleggingsbehov": ["arbeidstid"],
              "innsatsbehov": "SITUASJONSBESTEMT_INNSATS",
              "hovedmål": "BEHOLDEA"
            },
            "2452127907123": {
              "harHullICv": true,
              "alder": 24,
              "tilretteleggingsbehov": ["arbeidstid"],
              "innsatsbehov": "VARIG_TILPASSET_INNSATS",
              "hovedmål": "SKAFFERA"
            }
          },
          "@event_name": "kandidat_v2.DelCvMedArbeidsgiver",
          "@id": "74b0b8dd-315f-406f-9979-e0bec5bcc5b6",
          "@opprettet": "2023-02-09T09:46:01.027221527",
          "system_read_count": 0,
          "system_participating_services": [
            {
              "id": "6f52c0ce-0b66-4ee6-981b-3952113d225a",
              "time": "2023-02-09T09:46:00.879931755",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-675cfbd5fb-5r8dn",
              "image": "erere"
            },
            {
              "id": "74b0b8dd-315f-406f-9979-e0bec5bcc5b6",
              "time": "2023-02-09T09:46:01.027221527",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-675cfbd5fb-5r8dn",
              "image": "fdgsgsg"
            }
          ],
          "stillingsinfo": {
            "stillingsinfoid": "d55c3510-d263-42da-8785-3c92d3eb8732",
            "stillingsid": "b5919e46-9882-4b3c-8089-53ad02f26023",
            "eier": null,
            "notat": null,
            "stillingskategori": "STILLING"
          },
          "stilling": {
            "stillingstittel": "En fantastisk stilling"
          },
          "@forårsaket_av": {
            "id": "6f52c0ce-0b66-4ee6-981b-3952113d225a",
            "opprettet": "2023-02-09T09:46:00.879931755",
            "event_name": "kandidat_v2.DelCvMedArbeidsgiver"
          }
        }
    """.trimIndent()

    val meldingUtenStillingskategori = """
        {
          "stillingstittel": "Selger - GEDDON MALE KVADRAT",
          "organisasjonsnummer": "922332819",
          "kandidatlisteId": "83efd2dc-20dc-471c-90b1-fd819a941365",
          "tidspunkt": "2023-02-13T16:02:49.893+01:00",
          "stillingsId": "f3d5f94a-1931-4b6c-a27a-3910921ab3ba",
          "utførtAvNavIdent": "Z990281",
          "utførtAvNavKontorKode": "0314",
          "utførtAvVeilederFornavn": "F_Z990281",
          "utførtAvVeilederEtternavn": "E_Z990281",
          "arbeidsgiversEpostadresser": [
            "joar.aurdal@nav.no",
            "F_Z990281.E_Z990281@trygdeetaten.no"
          ],
          "kandidater": {
            "2920221987929": {
              "harHullICv": true,
              "alder": 53,
              "innsatsbehov": "SPESIELT_TILPASSET_INNSATS",
              "hovedmål": "SKAFFEA"
            },
            "2398700201334": {
              "harHullICv": false,
              "alder": 43,
              "tilretteleggingsbehov": [],
              "innsatsbehov": "SPESIELT_TILPASSET_INNSATS",
              "hovedmål": "SKAFFEA"
            }
          },
          "@event_name": "kandidat_v2.DelCvMedArbeidsgiver",
          "@id": "c56e15d0-5f3c-41f1-ad34-2181946b2e6b",
          "@opprettet": "2023-02-13T16:03:01.408500206",
          "system_read_count": 0,
          "system_participating_services": [
            {
              "id": "827197b4-70c6-4ad4-bff8-4d86439f0896",
              "time": "2023-02-13T16:03:01.280827429",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-7b55b58b8-74nhl",
              "image": "ghcr.io/navikt/rekrutteringsbistand-stilling-api/rekrutteringsbistand-stilling-api:62b51dc84bee899cada734cb9dc0ad9ccf702b78"
            },
            {
              "id": "c56e15d0-5f3c-41f1-ad34-2181946b2e6b",
              "time": "2023-02-13T16:03:01.408500206",
              "service": "rekrutteringsbistand-stilling-api",
              "instance": "rekrutteringsbistand-stilling-api-7b55b58b8-74nhl",
              "image": "ghcr.io/navikt/rekrutteringsbistand-stilling-api/rekrutteringsbistand-stilling-api:62b51dc84bee899cada734cb9dc0ad9ccf702b78"
            }
          ],
          "stillingsinfo": {
            "stillingsinfoid": "fcc512ae-f4db-4f4d-9488-903ad1ce5648",
            "stillingsid": "f3d5f94a-1931-4b6c-a27a-3910921ab3ba",
            "eier": {
              "navident": "Z990281",
              "navn": "F_Z990281 E_Z990281"
            },
            "notat": null,
            "stillingskategori": null
          },
          "stilling": {
            "stillingstittel": "Selger - GEDDON MALE KVADRAT"
          },
          "@forårsaket_av": {
            "id": "827197b4-70c6-4ad4-bff8-4d86439f0896",
            "opprettet": "2023-02-13T16:03:01.280827429",
            "event_name": "kandidat_v2.DelCvMedArbeidsgiver"
          }
        }
    """.trimIndent()

}
