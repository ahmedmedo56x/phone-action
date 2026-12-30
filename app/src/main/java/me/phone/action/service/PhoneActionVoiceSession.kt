package me.phone.action.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import me.phone.action.MainActivity

class PhoneActionVoiceSession(context: Context) : android.service.voice.VoiceInteractionSession(context) {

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
