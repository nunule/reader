package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReadingReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    ReminderScheduler.showNotification(
      context = context,
      title = "该翻开今天的书页啦",
      body = "打开 ReaderLife 继续阅读，延续你的阅读连续记录。"
    )
  }
}
