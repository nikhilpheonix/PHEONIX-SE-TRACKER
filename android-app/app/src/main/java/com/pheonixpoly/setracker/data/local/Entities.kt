package com.pheonixpoly.setracker.data.local

import androidx.room.*

@Entity(tableName = "local_shifts")
data class LocalShiftEntity(
    @PrimaryKey val id: String,
    val executiveId: Int,
    val shiftDate: String,
    val startTime: String,
    val startOdometer: Double, // Exact decimal preserved (e.g., 19450.3)
    val startOdoPhotoLocalPath: String,
    val startLat: Double?,
    val startLng: Double?,
    val endTime: String? = null,
    val endOdometer: Double? = null,
    val endOdoPhotoLocalPath: String? = null,
    val endLat: Double? = null,
    val endLng: Double? = null,
    val syncStatus: String = "PENDING" // PENDING, SYNCED, FAILED
)

@Entity(tableName = "local_shop_visits")
data class LocalShopVisitEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val shopId: Int?,
    val shopName: String,
    val dealerCode: String?,
    val arrivalTime: String,
    val departureTime: String?,
    val durationMinutes: Int?,
    val latitude: Double,
    val longitude: Double,
    val pincode: String = "Unavailable",
    val areaVillage: String = "Unavailable",
    val taluk: String = "Unavailable",
    val district: String = "Unavailable",
    val memoCategory: String,
    val memoNotes: String,
    val photoLocalPath: String,
    val syncStatus: String = "PENDING"
)

@Entity(tableName = "local_pjp_shops")
data class LocalPjpShopEntity(
    @PrimaryKey val assignmentId: Int,
    val shopId: Int,
    val dealerCode: String?,
    val companyName: String,
    val district: String,
    val taluk: String?,
    val visitDay: String?,
    val outstandingOs: Double,
    val totalSale: Double
)
