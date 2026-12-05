package io.github.agautheron.famstock

import android.app.Application
import android.content.Context
import io.github.agautheron.famstock.data.AppGraph
import io.github.agautheron.famstock.data.LoanReminders
import io.github.agautheron.famstock.data.SyncWorker

class FamStockApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        LoanReminders.createChannel(this)
        SyncWorker.schedulePeriodic(this)
    }
}

val Context.graph: AppGraph get() = (applicationContext as FamStockApp).graph
