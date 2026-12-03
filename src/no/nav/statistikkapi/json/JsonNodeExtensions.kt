package no.nav.statistikkapi.json

import tools.jackson.databind.JsonNode
import java.time.ZonedDateTime
import java.util.*

fun JsonNode.asZonedDateTime(): ZonedDateTime =
    asString().let(ZonedDateTime::parse)

fun JsonNode.asZonedDateTimeNullable(): ZonedDateTime? =
    asTextNullable()?.let(ZonedDateTime::parse)

fun JsonNode.asTextNullable() =
    if (isMissingNode || isNull) null else asString()

/** Gir verdien bare hvis noden er tekst, ellers null. For valgfrie felt der feil type ikke skal stoppe behandlingen. */
fun JsonNode.stringOrNull(): String? =
    if (isString) stringValue() else null

fun JsonNode.asIntNullable() = asTextNullable()?.toInt()

fun JsonNode.asBooleanNullable() = asTextNullable()?.toBoolean()

fun JsonNode.asUUID() = UUID.fromString(asString())

fun JsonNode.asUUIDNullable() = asTextNullable()?.let(UUID::fromString)

