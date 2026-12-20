package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_logs")
data class ScanLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val vehicleCategory: String,
    val ecuName: String,
    val protocolCode: String,
    val isDemoMode: Boolean,
    val dtcCount: Int,
    val dtcCodesSummary: String,
    val rpmSnapshot: Int,
    val coolantTempC: Int,
    val batteryVoltage: Float,
    val note: String = "",
)
