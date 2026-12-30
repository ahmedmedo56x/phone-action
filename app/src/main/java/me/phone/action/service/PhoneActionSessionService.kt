package me.phone.action.service

import android.annotation.TargetApi
import android.os.Build
import android.os.Bundle

@TargetApi(Build.VERSION_CODES.S)
class PhoneActionSessionService : android.app.VoiceInteractionSessionService() {
    override fun onCreateSession(args: Bundle?): android.app.VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}
