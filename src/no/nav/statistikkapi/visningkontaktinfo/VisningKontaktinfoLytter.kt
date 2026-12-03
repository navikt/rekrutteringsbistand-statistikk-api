package no.nav.statistikkapi.visningkontaktinfo

import com.github.navikt.tbd_libs.rapids_and_rivers.JsonMessage
import com.github.navikt.tbd_libs.rapids_and_rivers.River
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageContext
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageMetadata
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageProblems
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import io.micrometer.core.instrument.MeterRegistry
import no.nav.statistikkapi.json.asUUID
import no.nav.statistikkapi.json.asZonedDateTime
import no.nav.statistikkapi.logging.log
import no.nav.statistikkapi.stoppVedUgyldigMelding

class VisningKontaktinfoLytter(
    rapidsConnection: RapidsConnection,
    private val repository: VisningKontaktinfoRepository
) : River.PacketListener {

    init {
        River(rapidsConnection).apply {
            precondition { packet ->
                packet.requireValue("@event_name", "arbeidsgiversKandidatliste.VisningKontaktinfo")
                packet.forbidValue("@slutt_av_hendelseskjede", true)
            }
            validate {
                it.requireKey("aktørId", "stillingsId", "tidspunkt")
            }
        }.register(this)
    }

    override fun onPacket(
        packet: JsonMessage,
        context: MessageContext,
        metadata: MessageMetadata,
        meterRegistry: MeterRegistry
    ) {
        val aktørId = packet["aktørId"].asString()
        val stillingsId = packet["stillingsId"].asUUID()
        val tidspunkt = packet["tidspunkt"].asZonedDateTime()

        val alleredeLagret = repository.harAlleredeBlittLagret(aktørId, stillingsId, tidspunkt)

        if (alleredeLagret) {
            log.info("Melding om visning av kontaktinfo har allerede blitt lagret, så ignorerer melding")
        } else {
            repository.lagre(aktørId, stillingsId, tidspunkt)
        }

        packet["@slutt_av_hendelseskjede"] = true
        context.publish(packet.toJson())
    }

    override fun onError(problems: MessageProblems, context: MessageContext, metadata: MessageMetadata) {
        stoppVedUgyldigMelding(problems)
    }
}
