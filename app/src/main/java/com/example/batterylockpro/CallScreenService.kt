package com.example.batterylockpro

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log

class CallScreenService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        try {
            val handle = callDetails.handle
            val number = handle?.schemeSpecificPart ?: ""
            Log.d("CallScreenService", "Incoming handle=$handle number=$number")
            FeatureManager.get().initialize(applicationContext)
            FeatureManager.get().handleIncomingFromScreening(number)
        } catch (e: Exception) {
            Log.e("CallScreenService", "err", e)
        }

        // متعملش بلوك ولا رفض للمكالمة - سيبها ترن عادي
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, response)
    }
}