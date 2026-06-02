package com.example.driverwarning

import android.content.Context
import android.location.Geocoder
import android.util.Log
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class RouteCalculator(private val context: Context) {

    companion object {
        private const val TAG = "RouteCalculator"
        // Use the API key provided by the user
        private const val API_KEY = "AIzaSyBlnjDTo6CxrDBupRLdVcndHdDfONB7Jbc"
        private const val ROUTES_API_URL = "https://routes.googleapis.com/directions/v2:computeRoutes"
    }

    /**
     * Fetches a route from origin to destination and returns decoded points.
     * Supports both "lat,lon" and Address string inputs.
     */
    fun fetchRoute(originInput: String, destinationInput: String, currentLocation: LatLng?, callback: (List<LatLng>?, String?) -> Unit) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                // 1. Resolve Origin
                val originLatLng = withContext(Dispatchers.IO) {
                    when {
                        originInput.trim().isEmpty() -> currentLocation
                        isLatLng(originInput) -> parseLatLng(originInput)
                        else -> resolveAddress(originInput)
                    }
                }

                if (originLatLng == null) {
                    callback(null, "Could not resolve start location. Ensure GPS is locked or enter a valid position.")
                    return@launch
                }

                // 2. Resolve Destination
                val destinationLatLng = withContext(Dispatchers.IO) {
                    when {
                        isLatLng(destinationInput) -> parseLatLng(destinationInput)
                        else -> resolveAddress(destinationInput)
                    }
                }

                if (destinationLatLng == null) {
                    callback(null, "Could not resolve destination: $destinationInput")
                    return@launch
                }

                Log.d(TAG, "Route: $originLatLng -> $destinationLatLng")

                // 3. Fetch from API
                val result = withContext(Dispatchers.IO) {
                    makeRoutesApiCall(originLatLng, destinationLatLng)
                }

                if (result.first != null) {
                    callback(result.first, null)
                } else {
                    callback(null, "Failed to fetch route geometry: ${result.second ?: "API error"}")
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error in fetchRoute", e)
                callback(null, e.message ?: "Unknown error")
            }
        }
    }

    private fun isLatLng(input: String): Boolean {
        val parts = input.split(",")
        if (parts.size != 2) return false
        return parts[0].trim().toDoubleOrNull() != null && parts[1].trim().toDoubleOrNull() != null
    }

    private fun parseLatLng(input: String): LatLng? {
        val parts = input.split(",")
        val lat = parts[0].trim().toDoubleOrNull() ?: return null
        val lon = parts[1].trim().toDoubleOrNull() ?: return null
        return LatLng(lat, lon)
    }

    private fun resolveAddress(name: String): LatLng? {
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = geocoder.getFromLocationName(name, 1)
            if (addresses != null && addresses.isNotEmpty()) {
                LatLng(addresses[0].latitude, addresses[0].longitude)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Geocoder failed for $name", e)
            null
        }
    }

    private fun makeRoutesApiCall(origin: LatLng, destination: LatLng): Pair<List<LatLng>?, String?> {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(ROUTES_API_URL)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("X-Goog-Api-Key", API_KEY)
            connection.setRequestProperty("X-Goog-FieldMask", "routes.polyline.encodedPolyline")
            connection.doOutput = true

            // Create JSON request body
            val requestBody = JSONObject()
            
            val originObj = JSONObject()
            val originLoc = JSONObject()
            val originLatLng = JSONObject()
            originLatLng.put("latitude", origin.latitude)
            originLatLng.put("longitude", origin.longitude)
            originLoc.put("latLng", originLatLng)
            originObj.put("location", originLoc)
            requestBody.put("origin", originObj)

            val destObj = JSONObject()
            val destLoc = JSONObject()
            val destLatLng = JSONObject()
            destLatLng.put("latitude", destination.latitude)
            destLatLng.put("longitude", destination.longitude)
            destLoc.put("latLng", destLatLng)
            destObj.put("location", destLoc)
            requestBody.put("destination", destObj)

            requestBody.put("travelMode", "DRIVE")

            // Write output stream
            connection.outputStream.use { os ->
                val input = requestBody.toString().toByteArray(charset("utf-8"))
                os.write(input, 0, input.size)
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val response = StringBuilder()
                BufferedReader(InputStreamReader(connection.inputStream, "utf-8")).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        response.append(line)
                    }
                }
                
                Log.d(TAG, "Response: $response")
                
                val root = JSONObject(response.toString())
                val routes = root.optJSONArray("routes")
                if (routes == null || routes.length() == 0) {
                    val startStr = "%.4f,%.4f".format(origin.latitude, origin.longitude)
                    val destStr = "%.4f,%.4f".format(destination.latitude, destination.longitude)
                    return Pair(null, "Route not found from $startStr to $destStr. Check maps compatibility.")
                }

                val parseResult = parseResponse(response.toString())
                return if (parseResult.first != null) {
                    Pair(parseResult.first, null)
                } else {
                    Pair(null, parseResult.second ?: "Failed to parse Response")
                }
            } else {
                Log.e(TAG, "HTTP error code: $responseCode")
                val errorResponse = StringBuilder()
                val errorStream = connection.errorStream
                if (errorStream != null) {
                    BufferedReader(InputStreamReader(errorStream, "utf-8")).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            errorResponse.append(line)
                        }
                    }
                }
                Log.e(TAG, "Error response: $errorResponse")
                return Pair(null, "HTTP $responseCode: ${errorResponse.toString().take(100)}")
            }

        } catch (e: Exception) {
            Log.e(TAG, "Network error during Routes API call", e)
            return Pair(null, e.message ?: "Network error")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseResponse(jsonResponse: String): Pair<List<LatLng>?, String?> {
        try {
            val root = JSONObject(jsonResponse)
            val routes = root.optJSONArray("routes")
            if (routes == null || routes.length() == 0) {
                return Pair(null, "No routes array found in response")
            }
            val route = routes.getJSONObject(0)
            val polylineObj = route.optJSONObject("polyline")
            if (polylineObj == null) {
                return Pair(null, "Missing 'polyline' object in route response")
            }
            val encodedPolyline = polylineObj.optString("encodedPolyline")
            if (encodedPolyline.isNullOrEmpty()) {
                return Pair(null, "Missing 'encodedPolyline' string in route response")
            }
            
            Log.d(TAG, "Found encoded polyline: $encodedPolyline")
            val points = decodePolyline(encodedPolyline)
            return Pair(points, null)
            
        } catch (e: Exception) {
            Log.e(TAG, "JSON parsing error", e)
            return Pair(null, "JSON parsing exception: ${e.message}")
        }
    }

    /**
     * Decodes an encoded polyline string into a list of LatLng.
     * Implementation from standard Google Maps decoding algorithm.
     */
    private fun decodePolyline(encoded: String): List<LatLng> {
        val poly = ArrayList<LatLng>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0

        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dlat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dlng

            val p = LatLng(
                (lat.toDouble() / 1E5),
                (lng.toDouble() / 1E5)
            )
            poly.add(p)
        }
        return poly
    }
}
