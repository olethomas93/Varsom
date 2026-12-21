package com.appkungen.skredvarsel.models

import java.io.Serializable

/**
 * Ett døgns skredvarsel (Simple-endepunktet). Serializable fordi lister sendes mellom skjermer.
 * Nye felter har standardverdier, så gamle bufrede data fortsatt kan leses.
 */
data class AvalancheReport(
    val RegionName: String,
    val DangerLevel: String,
    val MainText: String,
    val ValidFrom: String,
    val PublishTime: String,
    val RegionId: Int? = null,
    val NextWarningTime: String? = null,
) : Serializable
