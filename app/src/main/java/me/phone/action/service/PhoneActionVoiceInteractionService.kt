package me.phone.action.service

import android.os.Bundle
import android.service.voice.VoiceInteractionService

class PhoneActionVoiceInteractionService : VoiceInteractionService() {
    override fun onGetSession(args: Bundle?): android.service.voice.VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}
