import requests
import json

api_key = "AIzaSyBlnjDTo6CxrDBupRLdVcndHdDfONB7Jbc"
url = "https://routes.googleapis.com/directions/v2:computeRoutes"

headers = {
    "Content-Type": "application/json",
    "X-Goog-Api-Key": api_key,
    "X-Goog-FieldMask": "routes.polyline.encodedPolyline,routes.legs.steps"
}

body = {
    "origin": {
        "location": {
            "latLng": {
                "latitude": 37.7749,
                "longitude": -122.4194
            }
        }
    },
    "destination": {
        "location": {
            "latLng": {
                "latitude": 37.7849,
                "longitude": -122.4094
            }
        }
    },
    "travelMode": "DRIVE"
}

response = requests.post(url, headers=headers, json=body)
print(response.status_code)
print(response.text)
