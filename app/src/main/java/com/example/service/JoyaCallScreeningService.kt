package com.example.service

import android.telecom.Call
import android.telecom.CallScreeningService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional CallScreeningService activated only if the user explicitly grants ROLE_CALL_SCREENING.
 * Never auto-blocks or drops calls silently; emits visible status to the app.
 */
class JoyaCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart ?: "Unknown number"
        _lastScreenedCall.value = "Incoming call detected: $number"
        // Default pass-through unless user explicitly configured decline via Telecom/CallScreening
        respondToCall(callDetails, CallResponse.Builder().build())
    }

    companion object {
        private val _lastScreenedCall = MutableStateFlow<String?>(null)
        val lastScreenedCall: StateFlow<String?> = _lastScreenedCall.asStateFlow()
    }
}
