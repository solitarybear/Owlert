package com.owlert.app

import android.app.Application
import com.owlert.app.alarm.EmergencyAlarm
import com.owlert.app.data.Store

class OwlertApp : Application() {
  override fun onCreate() {
    super.onCreate()
    Store.init(this)
    EmergencyAlarm.ensureChannel(this)
  }
}
