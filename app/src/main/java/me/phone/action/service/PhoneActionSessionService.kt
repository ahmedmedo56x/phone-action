package me.phone.action.service

import android.annotation.TargetApi
import android.os.Build
import android.os.Bundle

@TargetApi(Build.VERSION_CODES.S)
class PhoneActionSessionService : android.service.voice.VoiceInteractionSessionService() {
    override fun onCreateSession(args: Bundle?): android.service.voice.VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}
