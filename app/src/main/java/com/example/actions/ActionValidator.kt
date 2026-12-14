package com.example.actions

/**
 * Deterministically validates every ActionRequest against ActionRegistry schemas.
 * Rejects missing parameters, malformed numbers/emails/coordinates, oversized strings,
 * and dangerous URI or shell-like payloads before any execution occurs.
 */
object ActionValidator {

    private val PHONE_REGEX = Regex("^[+]?[0-9\\s\\-().]{3,28}$")
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val DANGEROUS_URI_SCHEMES = listOf("javascript:", "file://", "content://", "intent:#", "su ", "sh -c")

    fun validate(request: ActionRequest): ActionValidationResult {
        val definition = ActionRegistry.getOrNull(request.actionId)
            ?: return ActionValidationResult.Invalid(listOf("Action '${request.actionId}' is not registered."))

        val errors = mutableListOf<String>()
        val normalized = linkedMapOf<String, String>()
        val allowedNames = definition.params.map { it.name }.toSet()

        // Reject undeclared parameters so the model cannot smuggle extra fields
        request.parameters.keys.forEach { key ->
            if (key !in allowedNames) {
                errors += "Unexpected parameter '$key' for ${definition.id.key}."
            }
        }

        for (spec in definition.params) {
            val raw = request.parameters[spec.name]?.trim()
            if (raw.isNullOrEmpty()) {
                if (spec.required) {
                    errors += "Missing required parameter '${spec.name}'."
                }
                continue
            }

            if (raw.length > spec.maxLength) {
                errors += "Parameter '${spec.name}' exceeds max length (${spec.maxLength})."
                continue
            }

            val lowered = raw.lowercase()
            if (DANGEROUS_URI_SCHEMES.any { lowered.contains(it) }) {
                errors += "Parameter '${spec.name}' contains a disallowed scheme or command pattern."
                continue
            }

            when (spec.type) {
                ParamType.STRING -> normalized[spec.name] = raw
                ParamType.LONG -> {
                    val parsed = raw.toLongOrNull()
                    if (parsed == null) {
                        errors += "Parameter '${spec.name}' must be a valid integer."
                    } else {
                        normalized[spec.name] = parsed.toString()
                    }
                }
                ParamType.DOUBLE -> {
                    val parsed = raw.toDoubleOrNull()
                    if (parsed == null || parsed.isNaN() || parsed.isInfinite()) {
                        errors += "Parameter '${spec.name}' must be a valid decimal number."
                    } else {
                        normalized[spec.name] = parsed.toString()
                    }
                }
                ParamType.BOOLEAN -> {
                    val boolVal = when (lowered) {
                        "true", "1", "yes" -> "true"
                        "false", "0", "no" -> "false"
                        else -> null
                    }
                    if (boolVal == null) {
                        errors += "Parameter '${spec.name}' must be true or false."
                    } else {
                        normalized[spec.name] = boolVal
                    }
                }
                ParamType.PHONE -> {
                    if (!PHONE_REGEX.matches(raw)) {
                        errors += "Parameter '${spec.name}' is not a valid phone number."
                    } else {
                        normalized[spec.name] = raw
                    }
                }
                ParamType.EMAIL -> {
                    if (!EMAIL_REGEX.matches(raw)) {
                        errors += "Parameter '${spec.name}' is not a valid email address."
                    } else {
                        normalized[spec.name] = raw
                    }
                }
            }
        }

        // Domain-specific range validation
        when (request.actionId) {
            ActionId.SET_ALARM -> {
                val hour = normalized["hour"]?.toLongOrNull()
                val minute = normalized["minute"]?.toLongOrNull()
                if (hour != null && hour !in 0..23) errors += "Alarm hour must be between 0 and 23."
                if (minute != null && minute !in 0..59) errors += "Alarm minute must be between 0 and 59."
            }
            ActionId.SET_TIMER -> {
                val seconds = normalized["seconds"]?.toLongOrNull()
                if (seconds != null && seconds !in 1..86_400) {
                    errors += "Timer duration must be between 1 and 86400 seconds."
                }
            }
            ActionId.CREATE_CALENDAR_EVENT -> {
                val start = normalized["start_millis"]?.toLongOrNull()
                val end = normalized["end_millis"]?.toLongOrNull()
                if (start != null && end != null && end <= start) {
                    errors += "Calendar event end time must be after start time."
                }
            }
            ActionId.SAVE_LOCATION, ActionId.CALCULATE_DISTANCE -> {
                val lat = normalized["latitude"]?.toDoubleOrNull()
                val lon = normalized["longitude"]?.toDoubleOrNull()
                if (lat != null && lat !in -90.0..90.0) errors += "Latitude must be between -90 and 90."
                if (lon != null && lon !in -180.0..180.0) errors += "Longitude must be between -180 and 180."
            }
            ActionId.ADD_CALL_BLOCK_RULE -> {
                val type = normalized["rule_type"]?.uppercase()
                if (type != null && type != "ALLOW" && type != "BLOCK") {
                    errors += "rule_type must be ALLOW or BLOCK."
                } else if (type != null) {
                    normalized["rule_type"] = type
                }
            }
            else -> Unit
        }

        return if (errors.isEmpty()) {
            ActionValidationResult.Valid(normalized)
        } else {
            ActionValidationResult.Invalid(errors)
        }
    }
}
