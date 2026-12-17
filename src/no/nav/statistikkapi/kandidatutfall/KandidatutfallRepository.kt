package no.nav.statistikkapi.kandidatutfall

import no.nav.statistikkapi.StatistikkForespørsel
import no.nav.statistikkapi.kandidatutfall.Innsatsgruppe.Companion.innsatsgrupperSomIkkeErStandardinnsats
import no.nav.statistikkapi.kandidatutfall.SendtStatus.IKKE_SENDT
import no.nav.statistikkapi.kandidatutfall.Utfall.FATT_JOBBEN
import no.nav.statistikkapi.kandidatutfall.Utfall.PRESENTERT
import no.nav.statistikkapi.logging.log
import no.nav.statistikkapi.stillinger.StillingRepository
import no.nav.statistikkapi.stillinger.Stillingskategori
import java.sql.Date
import java.sql.ResultSet
import java.sql.Timestamp
import java.sql.Types
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.*
import javax.sql.DataSource

/**
 * Lagrer tidspunktet som norsk klokkeslett, uansett hvilken tidssone avsenderen bruker.
 * `2023-02-13T11:39Z` og `2023-02-13T12:39+01:00` lagres begge som `2023-02-13 12:39`.
 * Alle nye rader får dermed riktig norsk tid.
 *
 * TODO: Rett gamle rader og lagre tidspunktet med tidssone.
 * - Gamle rader: Før denne konverteringen ble tidssonen fjernet uten omregning. Rader fra meldinger sendt i UTC
 *   har derfor UTC-klokkeslett, 1–2 timer for tidlig. Det gjelder RegistrertFåttJobben for usynlige jobbsøkere
 *   og SlettetStillingOgKandidatliste fra rekrutteringsbistand-kandidat-api, fram til den begynte å sende norsk
 *   tid. Radene kan ikke skilles fra rader i norsk tid ut fra kolonnen alene, så rettingen må avgrenses på
 *   utfall, `synlig_kandidat` og tidsperiode før den kjøres.
 * - Lagring: Kolonnen `tidspunkt` er `timestamp` uten tidssone. Gjør den om til `timestamptz`, lagre øyeblikket
 *   og konverter eksplisitt til Europe/Oslo ved lesing og ved eksport til datavarehuset, slik at formatet i
 *   Avro-meldingen er uendret.
 */
private fun ZonedDateTime.tilLagretTidspunkt(): Timestamp =
    Timestamp.valueOf(withZoneSameInstant(ZoneId.of("Europe/Oslo")).toLocalDateTime())

data class AntallFåttJobben(
    val totalt: Int,
    val under30år: Int,
    val innsatsgruppeIkkeStandard: Int,
)

class KandidatutfallRepository(private val dataSource: DataSource) {

    fun lagreUtfall(vararg kandidatutfall: OpprettKandidatutfall) {
        kandidatutfall.forEach(this::lagreUtfall)
    }

    private fun lagreUtfall(kandidatutfall: OpprettKandidatutfall) {

        dataSource.connection.use {
            it.prepareStatement(
                """INSERT INTO $kandidatutfallTabell (
                               $aktorid,
                               $utfall,
                               $navident,
                               $navkontor,
                               $kandidatlisteid,
                               $stillingsid,
                               $synligKandidat,
                               $tidspunkt,
                               $hullICv,
                               $alder,
                               $innsatsbehov,
                               $hovedmål,
                               $rekrutteringstreffId
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
            ).apply {
                setString(1, kandidatutfall.aktørId)
                setString(2, kandidatutfall.utfall.name)
                setString(3, kandidatutfall.navIdent)
                setString(4, kandidatutfall.navKontor)
                setString(5, kandidatutfall.kandidatlisteId)
                setString(6, kandidatutfall.stillingsId)
                setBoolean(7, kandidatutfall.synligKandidat)
                setTimestamp(8, kandidatutfall.tidspunktForHendelsen.tilLagretTidspunkt())
                if (kandidatutfall.harHullICv != null) setBoolean(9, kandidatutfall.harHullICv) else setNull(9, 0)
                if (kandidatutfall.alder != null) setInt(10, kandidatutfall.alder) else setNull(10, 0)
                setString(11, kandidatutfall.innsatsbehov)
                setString(12, kandidatutfall.hovedmål)
                setObject(13, kandidatutfall.rekrutteringstreffId, Types.OTHER)
                executeUpdate()
            }
        }
    }

    fun kandidatutfallAlleredeLagret(kandidatutfall: OpprettKandidatutfall): Boolean {
        dataSource.connection.use {
            it.prepareStatement(
                """
                select 1 from $kandidatutfallTabell 
                where $aktorid = ?
                    and $kandidatlisteid = ?
                    and $utfall = ?
                    and $tidspunkt = ?
                    and $navident = ?
            """.trimIndent()
            ).apply {
                setString(1, kandidatutfall.aktørId)
                setString(2, kandidatutfall.kandidatlisteId)
                setString(3, kandidatutfall.utfall.toString())
                setTimestamp(4, kandidatutfall.tidspunktForHendelsen.tilLagretTidspunkt())
                setString(5, kandidatutfall.navIdent)
                val resultSet = executeQuery()
                return resultSet.next()
            }
        }
    }

    fun hentSisteUtfallForKandidatIKandidatliste(aktørId: String, kandidatlisteId: String): Kandidatutfall? {
        dataSource.connection.use {
            it.prepareStatement(
                """
                select * from $kandidatutfallTabell 
                where $aktorid = ?
                    and $kandidatlisteid = ?
                    ORDER BY $dbId DESC limit 1
            """.trimIndent()
            ).apply {
                setString(1, aktørId)
                setString(2, kandidatlisteId)
                val resultSet = executeQuery()
                return if (resultSet.next()) konverterTilKandidatutfall(resultSet)
                else null
            }

        }
    }

    fun hentSisteUtfallForKandidatIKandidatliste(kandidatutfall: OpprettKandidatutfall): Utfall? =
        hentSisteUtfallForKandidatIKandidatliste(kandidatutfall.aktørId, kandidatutfall.kandidatlisteId)?.utfall

    fun registrerSendtForsøk(utfall: Kandidatutfall) {
        dataSource.connection.use {
            it.prepareStatement(
                """UPDATE $kandidatutfallTabell
                      SET $antallSendtForsøk = ?,
                          $sisteSendtForsøk = ?
                    WHERE $dbId = ?"""
            ).apply {
                setInt(1, utfall.antallSendtForsøk + 1)
                setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()))
                setLong(3, utfall.dbId)
                executeUpdate()
            }
        }
    }

    fun registrerSomSendt(utfall: Kandidatutfall) {
        dataSource.connection.use {
            it.prepareStatement(
                """UPDATE $kandidatutfallTabell
                      SET $sendtStatus = ?
                    WHERE $dbId = ?"""
            ).apply {
                setString(1, SendtStatus.SENDT.name)
                setLong(2, utfall.dbId)
                executeUpdate()
            }
        }
    }

    fun hentUsendteUtfall(): List<Kandidatutfall> {
        dataSource.connection.use {
            val resultSet =
                it.prepareStatement("SELECT * FROM $kandidatutfallTabell WHERE $sendtStatus = '${IKKE_SENDT.name}' ORDER BY $dbId ASC")
                    .executeQuery()
            return generateSequence {
                if (resultSet.next()) konverterTilKandidatutfall(resultSet)
                else null
            }.toList()
        }
    }

    fun hentAntallPresentasjoner(forespørsel: StatistikkForespørsel): Int {
        val sql = "SELECT COUNT(presentasjoner.*) FROM ($sql_unikePresentasjonerPerPersonOgListe) AS presentasjoner"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallPresentasjonerUnder30År(forespørsel: StatistikkForespørsel): Int {
        val sql =
            "SELECT COUNT(presentasjoner.*) FROM ($sql_unikePresentasjonerPerPersonOgListe AND k1.$alder < 30) AS presentasjoner"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallPresentasjonerInnsatsgruppeIkkeStandard(forespørsel: StatistikkForespørsel): Int {
        val sql_innsatsgruppeIkkeStandard = innsatsgrupperSomIkkeErStandardinnsats.joinToString("', '", "'", "'")
        val sql =
            "SELECT COUNT(presentasjoner.*) FROM ($sql_unikePresentasjonerPerPersonOgListe AND k1.$innsatsbehov IN ($sql_innsatsgruppeIkkeStandard)) AS presentasjoner"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallFåttJobben(forespørsel: StatistikkForespørsel): Int {
        val sql = "SELECT COUNT(fåttjobben.*) FROM ($sql_unikeFåttjobbenPerPersonOgListe) AS fåttjobben"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallFåttJobbenUnder30År(forespørsel: StatistikkForespørsel): Int {
        val sql =
            "SELECT COUNT(fåttjobben.*) FROM ($sql_unikeFåttjobbenPerPersonOgListe AND k1.$alder < 30) AS fåttjobben"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallFåttJobbenInnsatsgruppeIkkeStandard(forespørsel: StatistikkForespørsel): Int {
        val sql_innsatsgruppeIkkeStandard = innsatsgrupperSomIkkeErStandardinnsats.joinToString(
            separator = "', '",
            prefix = "'",
            postfix = "'"
        )
        val sql =
            "SELECT COUNT(fåttjobben.*) FROM ($sql_unikeFåttjobbenPerPersonOgListe AND k1.$innsatsbehov IN ($sql_innsatsgruppeIkkeStandard)) AS fåttjobben"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    fun hentAntallFåttJobben(forespørsel: StatistikkForespørsel, kategori: Stillingskategori): AntallFåttJobben {
        val kategoriFilter = kategoriFilter(kategori)
        return AntallFåttJobben(
            totalt = antallFåttJobben(forespørsel, kategoriFilter, ekstraFilter = ""),
            under30år = antallFåttJobben(forespørsel, kategoriFilter, ekstraFilter = "AND k1.$alder < 30"),
            innsatsgruppeIkkeStandard = antallFåttJobben(
                forespørsel,
                kategoriFilter,
                ekstraFilter = "AND k1.$innsatsbehov IN ($sqlInnsatsgrupperIkkeStandard)"
            ),
        )
    }

    private fun antallFåttJobben(forespørsel: StatistikkForespørsel, kategoriFilter: String, ekstraFilter: String): Int {
        val sql =
            "SELECT COUNT(fåttjobben.*) FROM ($sql_unikeFåttjobbenPerPersonOgListe $kategoriFilter $ekstraFilter) AS fåttjobben"
        return executeHentStatistikkQuery(sql, forespørsel)
    }

    private fun kategoriFilter(kategori: Stillingskategori): String {
        val erFormidling = erStillingskategori(Stillingskategori.FORMIDLING)
        return when (kategori) {
            Stillingskategori.REKRUTTERINGSTREFF_FORMIDLING -> " AND k1.$rekrutteringstreffId IS NOT NULL"
            Stillingskategori.FORMIDLING -> " AND k1.$rekrutteringstreffId IS NULL AND $erFormidling"
            Stillingskategori.STILLING,
            Stillingskategori.JOBBMESSE -> " AND k1.$rekrutteringstreffId IS NULL AND (k1.$stillingsid IS NULL OR NOT ($erFormidling))"
        }
    }

    private fun erStillingskategori(kategori: Stillingskategori): String =
        "k1.$stillingsid IN (SELECT ${StillingRepository.uuidLabel} FROM ${StillingRepository.stillingtabell} WHERE ${StillingRepository.stillingskategoriLabel} = '${kategori.name}')"

    private fun executeHentStatistikkQuery(sqlQuery: String, forespørsel: StatistikkForespørsel): Int {
        log.debug("Skal forsøke å kjøre spørring: $sqlQuery")
        dataSource.connection.use {
            val resultSet = it.prepareStatement(sqlQuery).apply {
                setTimestamp(1, Timestamp.valueOf(forespørsel.fra))
                setTimestamp(2, Timestamp.valueOf(forespørsel.til))
                setString(3, forespørsel.navKontor)
            }.executeQuery()
            if (resultSet.next()) {
                return resultSet.getInt(1)
            } else {
                val msg =
                    "Databasespørringen ga ingen rader, og det burde ikke skje fordi spørringen skal være en 'select count(...) ...'. Spørringen var: $sqlQuery"
                throw RuntimeException(msg)
            }
        }
    }

    fun hentAntallPresentertForAlleNavKontor(): Int {
        dataSource.connection.use {
            val resultSet = it.prepareStatement(
                """
                SELECT COUNT(unike_presenteringer_per_person_og_liste.*) FROM (
                    SELECT DISTINCT $aktorid, $kandidatlisteid FROM $kandidatutfallTabell
                      WHERE ($utfall = '${FATT_JOBBEN.name}' OR $utfall = '${PRESENTERT.name}')
                ) as unike_presenteringer_per_person_og_liste
            """.trimIndent()
            ).executeQuery()

            if (resultSet.next()) {
                return resultSet.getInt(1)
            } else {
                throw RuntimeException("Prøvde å hente antall presenterte kandidater fra databasen")
            }
        }
    }

    fun hentAntallFåttJobbenForAlleNavKontor(): Int {
        dataSource.connection.use {
            val resultSet = it.prepareStatement(
                """
                SELECT COUNT(unike_presenteringer_per_person_og_liste.*) FROM (
                    SELECT DISTINCT $aktorid, $kandidatlisteid FROM $kandidatutfallTabell
                      WHERE ($utfall = '${FATT_JOBBEN.name}')
                ) as unike_presenteringer_per_person_og_liste
            """.trimIndent()
            ).executeQuery()

            if (resultSet.next()) {
                return resultSet.getInt(1)
            } else {
                throw RuntimeException("Prøvde å hente antall presenterte kandidater fra databasen")
            }
        }
    }

    class UtfallElement(
        val harHull: Boolean?,
        val alder: Int?,
        val tidspunkt: LocalDateTime,
        val synligKandidat: Boolean
    )

    private fun ResultSet.toUtfallElement() = UtfallElement(
        harHull = if (getObject(1) == null) null else getBoolean(1),
        alder = if (getObject(2) == null) null else getInt(2),
        tidspunkt = getTimestamp(3).toLocalDateTime(),
        synligKandidat = if (getObject(4) == null) false else getBoolean(4)
    )

    fun hentUtfallPresentert(fraOgMed: LocalDate): List<UtfallElement> {
        dataSource.connection.use {
            val resultSet = it.prepareStatement(
                """
                    with KANDIDATER_SOM_FIKK_JOBBEN_UTEN_AA_HA_BLITT_PRESENTERT_FØRST as (
                        SELECT $hullICv, $alder, $tidspunkt, $synligKandidat FROM $kandidatutfallTabell k1,
                            (SELECT MIN($dbId) as $dbId from $kandidatutfallTabell k2
                            WHERE k2.$tidspunkt >= ?
                            GROUP BY $aktorid, $kandidatlisteid) as k2

                        WHERE k1.$dbId = k2.$dbId
                        AND k1.$utfall = '${FATT_JOBBEN.name}'
                    ),
                    PRESENTERTE_KANDIDATER as (
                        SELECT $hullICv, $alder, $tidspunkt, $synligKandidat from $kandidatutfallTabell k1,
                            (
                                SELECT MAX($dbId) as maksId from $kandidatutfallTabell k2
                                WHERE k2.$utfall = '${PRESENTERT}'
                                GROUP BY $aktorid, $kandidatlisteid
                            ) k2
                        WHERE $tidspunkt >= ?
                        AND $dbId = k2.maksId
                    )
                    SELECT $hullICv, $alder, $tidspunkt, $synligKandidat from KANDIDATER_SOM_FIKK_JOBBEN_UTEN_AA_HA_BLITT_PRESENTERT_FØRST
                    UNION ALL
                    SELECT $hullICv, $alder, $tidspunkt, $synligKandidat from PRESENTERTE_KANDIDATER;
                """.trimIndent()
            ).apply {
                setDate(1, Date.valueOf(fraOgMed))
                setDate(2, Date.valueOf(fraOgMed))
            }.executeQuery()
            val utfallElementer = mutableListOf<UtfallElement>()

            while (resultSet.next()) {
                utfallElementer += resultSet.toUtfallElement()
            }
            return utfallElementer
        }
    }

    fun hentUtfallFåttJobben(fraOgMed: LocalDate): List<UtfallElement> {
        dataSource.connection.use {
            val resultSet = it.prepareStatement(
                """
                SELECT telleliste.$hullICv, telleliste.$alder, tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon.$tidspunkt, telleliste.$synligKandidat FROM $kandidatutfallTabell telleliste,
                  (SELECT MIN($dbId) as minId, tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$tidspunkt FROM $kandidatutfallTabell tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon,
                    (SELECT MAX($dbId) as maksId, senesteUtfallITidsromOgFåttJobben.$tidspunkt FROM $kandidatutfallTabell tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon,
                      (SELECT senesteUtfallITidsromOgFåttJobben.$aktorid, senesteUtfallITidsromOgFåttJobben.$kandidatlisteid, senesteUtfallITidsromOgFåttJobben.$tidspunkt FROM $kandidatutfallTabell senesteUtfallITidsromOgFåttJobben,
                          (SELECT MAX($dbId) as maksId FROM $kandidatutfallTabell senesteUtfallITidsrom
                          WHERE senesteUtfallITidsrom.$tidspunkt >= ?
                          GROUP BY senesteUtfallITidsrom.$aktorid, senesteUtfallITidsrom.$kandidatlisteid) as senesteUtfallITidsrom
                      WHERE senesteUtfallITidsromOgFåttJobben.$dbId = senesteUtfallITidsrom.maksId
                      AND senesteUtfallITidsromOgFåttJobben.$utfall = '${FATT_JOBBEN.name}') as senesteUtfallITidsromOgFåttJobben
                    WHERE tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$aktorid = senesteUtfallITidsromOgFåttJobben.$aktorid
                    AND tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$kandidatlisteid = senesteUtfallITidsromOgFåttJobben.$kandidatlisteid
                    GROUP BY tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$aktorid, tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$kandidatlisteid, tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$utfall, senesteUtfallITidsromOgFåttJobben.$tidspunkt) as tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon
                  WHERE tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon.$dbId = tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.maksId
                  GROUP BY tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon.$aktorid, tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon.$kandidatlisteid, tidligsteUtfallPaaAktorIdKandidatlisteKombinasjon.$tidspunkt) as tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon
                WHERE  telleliste.$dbId = tidligsteUtfallPaaAktorIdKandidatlisteUtfallKombinasjon.minId
            """
            ).apply {
                setDate(1, Date.valueOf(fraOgMed))
            }.executeQuery()
            val utfallElementer = mutableListOf<UtfallElement>()

            while (resultSet.next()) {
                utfallElementer += resultSet.toUtfallElement()
            }
            return utfallElementer
        }
    }

    fun hentAlleUtfallTilhørendeKandidatliste(kandidatlisteIdVerdi: String): List<Kandidatutfall> {
        dataSource.connection.use {
            val resultSet =
                it.prepareStatement("SELECT * FROM $kandidatutfallTabell WHERE $kandidatlisteid = ? ORDER BY $dbId DESC")
                    .apply {
                        setString(1, kandidatlisteIdVerdi)
                    }
                    .executeQuery()

            return generateSequence {
                if (resultSet.next()) konverterTilKandidatutfall(resultSet)
                else null
            }.toList()
        }
    }

    companion object {
        const val dbId = "id"
        const val kandidatutfallTabell = "kandidatutfall"
        const val aktorid = "aktorid"
        const val utfall = "utfall"
        const val navident = "navident"
        const val navkontor = "navkontor"
        const val kandidatlisteid = "kandidatlisteid"
        const val stillingsid = "stillingsid"
        const val synligKandidat = "synlig_kandidat"
        const val tidspunkt = "tidspunkt"
        const val hullICv = "hull_i_cv"
        const val innsatsbehov = "innsatsbehov"
        const val hovedmål = "hovedmaal"
        const val sendtStatus = "sendt_status"
        const val antallSendtForsøk = "antall_sendt_forsok"
        const val sisteSendtForsøk = "siste_sendt_forsok"
        const val alder = "alder"
        const val rekrutteringstreffId = "rekrutteringstreff_id"

        fun konverterTilKandidatutfall(resultSet: ResultSet): Kandidatutfall =
            Kandidatutfall(
                dbId = resultSet.getLong(dbId),
                aktorId = resultSet.getString(aktorid),
                utfall = Utfall.valueOf(resultSet.getString(utfall)),
                navIdent = resultSet.getString(navident),
                navKontor = resultSet.getString(navkontor),
                kandidatlisteId = UUID.fromString(resultSet.getString(kandidatlisteid)),
                stillingsId = UUID.fromString(resultSet.getString(stillingsid)),
                synligKandidat = if (resultSet.getObject(synligKandidat) == null) null else
                    resultSet.getBoolean(synligKandidat),
                hullICv = if (resultSet.getObject(hullICv) == null) null else resultSet.getBoolean(hullICv),
                innsatsbehov = resultSet.getString(innsatsbehov),
                hovedmål = resultSet.getString(hovedmål),
                tidspunkt = resultSet.getTimestamp(tidspunkt).toLocalDateTime(),
                antallSendtForsøk = resultSet.getInt(antallSendtForsøk),
                sendtStatus = SendtStatus.valueOf(resultSet.getString(sendtStatus)),
                sisteSendtForsøk = resultSet.getTimestamp(sisteSendtForsøk)?.toLocalDateTime(),
                alder = if (resultSet.getObject(alder) == null) null else resultSet.getInt(alder),
                rekrutteringstreffId = resultSet.getObject(rekrutteringstreffId, UUID::class.java),
            )

        private val sq_unikeUtfallPerPersonOgListe = """
            SELECT DISTINCT k1.$aktorid, k1.$kandidatlisteid FROM $kandidatutfallTabell k1,
                (SELECT MAX($dbId) as maksDbid FROM $kandidatutfallTabell k2
                    WHERE k2.$tidspunkt BETWEEN ? AND ?
                    GROUP BY $aktorid, $kandidatlisteid
                ) as k2
             WHERE k1.$navkontor = ?
              AND k1.$dbId = k2.maksDbid
    """.trimIndent()

        private val sql_unikeFåttjobbenPerPersonOgListe =
            "$sq_unikeUtfallPerPersonOgListe AND k1.$utfall = '${FATT_JOBBEN.name}'"

        private val sqlInnsatsgrupperIkkeStandard =
            innsatsgrupperSomIkkeErStandardinnsats.joinToString(separator = "', '", prefix = "'", postfix = "'")

        private val sql_unikePresentasjonerPerPersonOgListe =
            "$sq_unikeUtfallPerPersonOgListe AND (k1.$utfall = '${FATT_JOBBEN.name}' OR k1.$utfall = '${PRESENTERT.name}')"
    }
}
