package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FluxDao {

    @Query("SELECT * FROM scan_runs ORDER BY timestampMs DESC LIMIT 25")
    fun observeRuns(): Flow<List<ScanRunEntity>>

    @Query("SELECT * FROM provenance_records ORDER BY timestampMs DESC LIMIT 150")
    fun observeProvenanceRecords(): Flow<List<ProvenanceRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: ScanRunEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProvenanceRecords(records: List<ProvenanceRecordEntity>)

    @Query("UPDATE provenance_records SET isUnfolded = 1, verifiedSha256 = :verifiedHash, verifiedOk = :verifiedOk WHERE id = :recordId")
    suspend fun markUnfolded(recordId: String, verifiedHash: String, verifiedOk: Boolean)
}
