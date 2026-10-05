package ca.weeklydeals.app

import android.app.Application
import ca.weeklydeals.app.core.AppContainer

class WeeklyDealsApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
