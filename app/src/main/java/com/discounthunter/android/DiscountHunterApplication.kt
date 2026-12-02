package com.discounthunter.android

import android.app.Application
import com.discounthunter.android.di.AppContainer

class DiscountHunterApplication : Application() {
  val container: AppContainer by lazy { AppContainer(this) }
}
