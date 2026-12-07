package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_runs")
data class ScanRunEntity(
    @PrimaryKey val runId: String,
    val timestampMs: Long,
    val sourceLabel: String,
    val destinationLabel: String,
    val isDryRun: Boolean,
    val totalCopied: Int,
    val totalStubs: Int,
    val totalCapsules: Int,
    val totalVerifiedOk: Int,
    val sourceMutationsCount: Int,
    val bytesWritten: Long,
    val bytesSaved: Long
)

@Entity(tableName = "provenance_records")
data class ProvenanceRecordEntity(
    @PrimaryKey val id: String,
    val runId: String,
    val sourceName: String,
    val sourceRelativePath: String,
    val sourceUriOrPath: String,
    val isSafSource: Boolean,
    val destRelativePath: String,
    val destUriOrPath: String,
    val isSafDest: Boolean,
    val actionName: String,
    val expectedSha256: String,
    val verifiedSha256: String,
    val verifiedOk: Boolean,
    val originalSizeBytes: Long,
    val writtenSizeBytes: Long,
    val isUnfolded: Boolean,
    val timestampMs: Long
)
