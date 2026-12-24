package com.daemonlogic.spotton.data.db

import android.content.Context
import androidx.room.Room

object SpottonDatabaseProvider {
    fun create(context: Context, inMemory: Boolean = false): SpottonDatabase =
        if (inMemory) {
            Room.inMemoryDatabaseBuilder(context, SpottonDatabase::class.java).build()
        } else {
            Room
                .databaseBuilder(context, SpottonDatabase::class.java, "spotton.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
}
