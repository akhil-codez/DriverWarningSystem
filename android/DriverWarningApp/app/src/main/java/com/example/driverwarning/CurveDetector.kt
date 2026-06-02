package com.example.driverwarning

import android.location.Location
import android.util.Log
import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

enum class CurveSeverity {
    SAFE, MILD, URGENT
}

data class CurveStatus(
    val severity: CurveSeverity,
    val msg: String,
    val distanceToCurve: Double // in meters
)

class CurveDetector {

    companion object {
        private const val TAG = "CurveDetector"
        private const val LOOKAHEAD_METERS = 100.0
        private const val CURVE_THRESHOLD_MILD = 45.0 // degrees change (was 20)
        private const val CURVE_THRESHOLD_URGENT = 75.0 // degrees change (was 45)
    }

    /**
     * Detects if there is a curve ahead on the route.
     */
    fun detectCurveAhead(route: List<LatLng>?, currentLocation: Location?): CurveStatus {
        if (route == null || route.isEmpty() || currentLocation == null) {
            return CurveStatus(CurveSeverity.SAFE, "No route or location", 0.0)
        }

        // 1. Find closest point on route
        val closestIndex = findClosestPointIndex(route, currentLocation)
        if (closestIndex == -1) {
            return CurveStatus(CurveSeverity.SAFE, "No close point on route", 0.0)
        }

        var maxAngleChange = 0.0
        var curveDistance = -1.0
        val startIndex = max(0, closestIndex - 1)

        val currentBearing = if (currentLocation.hasBearing() && currentLocation.speed > 1.0f) {
            currentLocation.bearing.toDouble()
        } else {
            if (startIndex < route.size - 1) bearingBetween(route[startIndex], route[startIndex + 1]) else 0.0
        }

        for (i in startIndex until route.size - 1) {
            val p1 = route[i]
            val p2 = route[i + 1]
            
            val distToSegment = distanceBetween(LatLng(currentLocation.latitude, currentLocation.longitude), p1)

            if (distToSegment > 500.0) continue

            if (distToSegment <= LOOKAHEAD_METERS || distanceBetween(LatLng(currentLocation.latitude, currentLocation.longitude), p2) <= LOOKAHEAD_METERS) {
                val segBearing = bearingBetween(p1, p2)
                val angleDiff = Math.abs(angleDifference(currentBearing, segBearing))

                if (angleDiff > maxAngleChange) {
                    maxAngleChange = angleDiff
                    if (curveDistance < 0 && angleDiff > CURVE_THRESHOLD_MILD) {
                        curveDistance = distToSegment
                    }
                }
            }
        }


        Log.v(TAG, "Lookahead finished. Max angle change: $maxAngleChange deg")

        return when {
            maxAngleChange > CURVE_THRESHOLD_URGENT -> {
                CurveStatus(CurveSeverity.URGENT, "⚠️ Sharp Curve Ahead!", curveDistance)
            }
            maxAngleChange > CURVE_THRESHOLD_MILD -> {
                CurveStatus(CurveSeverity.MILD, "⚠️ Curve Ahead", curveDistance)
            }
            else -> {
                CurveStatus(CurveSeverity.SAFE, "Path is straight", 0.0)
            }
        }
    }

    private fun findClosestPointIndex(route: List<LatLng>, location: Location): Int {
        var minDistance = Double.MAX_VALUE
        var closestIndex = -1

        for (i in route.indices) {
            val polyPoint = route[i]
            val distance = distanceBetween(LatLng(location.latitude, location.longitude), polyPoint)
            if (distance < minDistance) {
                minDistance = distance
                closestIndex = i
            }
        }

        // Optional: If we are too far from the route (e.g., > 1000m), return -1
        if (minDistance > 1000.0) {
            Log.w(TAG, "Closest point is too far: $minDistance m")
            return -1
        }

        return closestIndex
    }

    /**
     * Calculates distance in meters between two LatLng points using Haversine formula.
     */
    private fun distanceBetween(p1: LatLng, p2: LatLng): Double {
        val results = FloatArray(1)
        Location.distanceBetween(p1.latitude, p1.longitude, p2.latitude, p2.longitude, results)
        return results[0].toDouble()
    }

    /**
     * Calculates initial bearing from p1 to p2 in degrees (0 to 360).
     */
    private fun bearingBetween(p1: LatLng, p2: LatLng): Double {
        val lat1 = Math.toRadians(p1.latitude)
        val lon1 = Math.toRadians(p1.longitude)
        val lat2 = Math.toRadians(p2.latitude)
        val lon2 = Math.toRadians(p2.longitude)

        val dLon = lon2 - lon1
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val brng = Math.toDegrees(atan2(y, x))
        return (brng + 360) % 360
    }

    /**
     * Calculates the minimum angle difference between two bearings in degrees.
     */
    private fun angleDifference(b1: Double, b2: Double): Double {
        val diff = (b2 - b1 + 180) % 360 - 180
        return if (diff < -180) diff + 360 else diff
    }
}
