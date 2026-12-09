package no.nav.statistikkapi.stillinger

import no.nav.statistikkapi.logging.log
import java.sql.ResultSet
import java.util.*
import javax.sql.DataSource

class StillingRepository(private val dataSource: DataSource) {


    fun lagreStilling(stillingsuuid: String, stillingskategori: Stillingskategori?) {
        dataSource.connection.use {
            it.prepareStatement(
                """INSERT INTO $stillingtabell (
                               $uuidLabel,
                               $stillingskategoriLabel
                ) VALUES (?, ?) ON CONFLICT ($uuidLabel) DO NOTHING"""
            ).run {
                setString(1, stillingsuuid)
                setString(2, stillingskategori?.name)
                executeUpdate()
            }
        }

    }

    fun hentStilling(stillingsId: UUID): Stilling? = hentStilling(stillingsId.toString())


    private fun hentStilling(stillingUuid: String): Stilling? =
        dataSource.connection.use {
            val resultSet = it.prepareStatement(
                """
                    SELECT $uuidLabel, $stillingskategoriLabel from $stillingtabell
                    WHERE $uuidLabel = ?
                """.trimIndent()
            ).apply {
                setString(1, stillingUuid)
            }.executeQuery()

            if (resultSet.next()) return konverterTilStilling(resultSet) else null
        }

    companion object {
        const val stillingtabell = "stilling"
        const val uuidLabel = "uuid"
        const val stillingskategoriLabel = "stillingskategori"

        fun konverterTilStilling(rs: ResultSet) = Stilling(
            uuid = rs.getString(uuidLabel),
            stillingskategori = Stillingskategori.fraNavn(rs.getString(stillingskategoriLabel).also {
                if (it == null) log.info("Stillingskategori var null i databasen for stillingsID $uuidLabel. Tolker det som at dette er en vanlig stilling og bruker verdien ${Stillingskategori.STILLING} videre istedenfor null")
            })
        )

    }
}

