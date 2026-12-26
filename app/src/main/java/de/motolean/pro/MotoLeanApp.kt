package de.motolean.pro

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import de.motolean.pro.ui.state.MainViewModel

/** A recording belongs to the application process, not to an Activity instance. */
class MotoLeanApp : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    val telemetryModel: MainViewModel
        get() = ViewModelProvider(this, ViewModelProvider.AndroidViewModelFactory.getInstance(this))[MainViewModel::class.java]
}
