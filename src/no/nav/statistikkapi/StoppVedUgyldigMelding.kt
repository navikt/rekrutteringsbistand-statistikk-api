package no.nav.statistikkapi

import com.github.navikt.tbd_libs.rapids_and_rivers.River
import com.github.navikt.tbd_libs.rapids_and_rivers_api.MessageProblems
import no.nav.statistikkapi.logging.SecureLogLogger.Companion.secure
import no.nav.statistikkapi.logging.log

/**
 * Stopper konsumeringen når en melding som har passert preconditions, ikke består valideringen.
 * Exceptionen gjør at Rapids & Rivers ikke committer offset for meldingen og stopper consumeren,
 * slik at meldingen ikke går tapt.
 *
 * `problems.toString()` inneholder bare feillisten. `toExtendedReport()` inneholder hele meldingen
 * med personopplysninger og skal derfor bare logges til team-logs.
 */
fun River.PacketListener.stoppVedUgyldigMelding(problems: MessageProblems): Nothing {
    val lytter = this::class.simpleName
    log.error("Feil ved lesing av melding for $lytter, stopper konsumering. Se team-logs for detaljer.\n$problems")
    secure(log).error("Feil ved lesing av melding for $lytter:\n${problems.toExtendedReport()}")
    error("Ugyldig melding for $lytter")
}
