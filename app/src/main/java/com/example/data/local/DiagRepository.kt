package com.example.data.local

import kotlinx.coroutines.flow.Flow

class DiagRepository(private val diagDao: DiagDao) {
    val allLogs: Flow<List<ScanLogEntity>> = diagDao.observeAllLogs()

    suspend fun saveLog(log: ScanLogEntity): Long = diagDao.insertLog(log)

    suspend fun deleteLog(id: Long) = diagDao.deleteLogById(id)

    suspend fun clearAll() = diagDao.clearAllLogs()
}
