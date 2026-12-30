package me.phone.action.service

import android.annotation.TargetApi
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionSession

@TargetApi(Build.VERSION_CODES.S)
class PhoneActionSessionService : android.service.voice.VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}
