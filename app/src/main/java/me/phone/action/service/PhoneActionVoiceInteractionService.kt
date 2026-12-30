package me.phone.action.service

import android.annotation.TargetApi
import android.app.VoiceInteractionSession
import android.app.VoiceInteractionSessionService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.view.View
import me.phone.action.MainActivity

class PhoneActionVoiceInteractionService : VoiceInteractionService() {
    override fun onGetSession(args: Bundle?): VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}

@TargetApi(Build.VERSION_CODES.S)
class PhoneActionSessionService : VoiceInteractionSessionService() {
    override fun onCreateSession(args: Bundle?): VoiceInteractionSession {
        return PhoneActionVoiceSession(this)
    }
}

class PhoneActionVoiceSession(context: Context) : VoiceInteractionSession(context) {

    override fun onCreateContentView(): View? = null

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        IncomingCommandBus.requestListening()
        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(IncomingCommandBus.EXTRA_START_LISTENING, true)
        }
        runCatching { context.startActivity(launch) }
        finish()
    }
}
