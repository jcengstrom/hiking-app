# Trailbound

Trailbound is an Android app for finding hiking trails, downloading maps before losing cell service, and recording a hike from start to finish. Hikers can compare routes by distance, difficulty, and elevation before heading out, then review their recorded path and stats afterward.

## See Trailbound in action

| Explore nearby trails | Preview a route | Record and save a hike |
| :---: | :---: | :---: |
| <img src="docs/media/explore.png" alt="Trailbound’s Explore map showing nearby trail lines and markers" width="220" /> | <img src="docs/media/trail-details.png" alt="Coyote Trail details showing the route, map download button, distance, and elevation gain" width="220" /> | <img src="docs/media/trailbound-demo.gif" alt="Animated walkthrough showing trail details, live GPS tracking, and a completed hike in Trips" width="220" /> |

The walkthrough uses cached OpenStreetMap trail data and simulated GPS on an Android emulator. [Open the full-size demo](docs/media/trailbound-demo.gif)

## Main features

- **Find a trail.** Browse a map or list, search by trail name or place, and filter by difficulty, route type, or length.
- **Plan the hike.** Preview the route, check trailhead coordinates and mapped waypoints, view an elevation profile when data is available, and save favorites.
- **Download maps for offline use.** Save a map around a selected trail before leaving coverage. Choose from Standard, Topographic, and Satellite styles. Topographic and Satellite use U.S. coverage from USGS.
- **Follow and record a hike.** See the planned route, your GPS position, and remaining distance as you go. Pause or resume recording from the app or its notification, including when the screen is locked.
- **Review the trip.** Open Trips to see the recorded path, elapsed time, distance, pace, and elevation statistics where available.

## How it works

Trailbound uses Kotlin, Jetpack Compose, and Material 3 for the Android UI, MapLibre Native for maps, and OkHttp for network requests.

- Trail discovery caches area searches on the device and falls back from OpenStreetMap data to USGS trail data where available. [Trail search code](app/src/main/java/com/example/hikingapp/NearbyTrails.kt)
- Offline maps download the area around a route for each selected map style so hikers can view it without a data connection. [Offline map code](app/src/main/java/com/example/hikingapp/OfflineMaps.kt)
- A foreground location service collects GPS points in the background. Route logic estimates progress along the planned path. [Hike recording service](app/src/main/java/com/example/hikingapp/HikeRecordingService.kt), [Route logic](app/src/main/java/com/example/hikingapp/HikeNavigation.kt)

## Project contributions

I designed, built, and tested Trailbound as a solo project. I built the Android UI, integrated trail and elevation data, and implemented offline maps, GPS navigation, and hike recording. I wrote the unit tests for trail filtering, route classification, and navigation.

## Get started

1. Clone the repository from GitHub’s **Code** menu and open the project root in Android Studio.
2. Install **Android SDK Platform 36**, set the Gradle JDK to **17** or use the JDK bundled with a compatible Android Studio, and sync the project. [Android Gradle Plugin compatibility](https://developer.android.com/build/releases/agp-9-0-0-release-notes)
3. Run the **app** configuration on an Android 10 (API 29) or newer device or emulator. Grant location access to find trails near you and record a hike.
4. With an internet connection, open **Explore**, choose a trail, and use **Download maps** in its details to prepare for offline use.

Run the unit tests from the project root. [Test source](app/src/test/java/com/example/hikingapp)

```sh
./gradlew :app:testDebugUnitTest
```

Use this command in Windows PowerShell.

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## Data credits

Trail and map data come from OpenStreetMap and the U.S. Geological Survey. OpenFreeMap provides the standard basemap, and OpenTopoData provides elevation samples. [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), [USGS The National Map](https://www.usgs.gov/programs/national-geospatial-program/national-map), [OpenFreeMap](https://openfreemap.org/), [OpenTopoData](https://www.opentopodata.org/)
