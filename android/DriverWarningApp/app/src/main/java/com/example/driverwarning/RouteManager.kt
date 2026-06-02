package com.example.driverwarning

import com.google.android.gms.maps.model.LatLng
import java.util.concurrent.atomic.AtomicReference

object RouteManager {
    private val currentRoute = AtomicReference<List<LatLng>?>(null)

    fun setRoute(route: List<LatLng>?) {
        currentRoute.set(route)
    }

    fun getRoute(): List<LatLng>? {
        return currentRoute.get()
    }

    fun clearRoute() {
        currentRoute.set(null)
    }
}
