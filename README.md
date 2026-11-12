# hiking-app
Hiking app group project for CSCI 5250 -- Human Centered Computing

## Trailbound Android prototype

Open this repository folder in Android Studio, let Gradle sync, and run the app on an emulator or Android device running Android 10 or later. Install Android SDK 36 if prompted.

The prototype includes nearby trail search, automatic map-area searches, filters, trail details with elevation profiles, saved trails, hike recording, trip statistics, dark appearance, and metric units. Start a designated hike or record freely from the Explore map. It uses MapLibre, OpenFreeMap, OpenStreetMap, USGS, and OpenTopoData without API keys.

For nearby results, allow location access and use the map's centering button. On an emulator, set a location in Extended Controls. North American searches use a regional OpenStreetMap Overpass service, with other public services and USGS as fallbacks. Recent search areas are cached on the device. New searches and map downloads need internet access, and public service availability can vary.

Standard, USGS topographic, and USGS satellite maps can be downloaded from Trail details in supported areas. Before starting a hike, choose a downloaded or online map. Navigation marks the saved area boundary and shows whether you are inside or outside it. A direction arrow follows GPS movement. Recording continues through a foreground location service when the screen is locked or the app is in the background; Android force-stop ends the service.

Trail results can represent incomplete mapped segments, and some metadata is missing. Elevation profiles depend on the source terrain data; recorded elevation and pace depend on GPS quality. Saved trails, downloaded maps, and trips stay on the device.

## Apps To Investigate (manually):
- AllTrails - iOS, Android
- Gaia GPS - iOS, Android
- Hiking Project - iOS, Android
- FarOut - iOS, Android
- Avenza Maps - iOS, Android
- CalTopo - iOS, Android
- Komoot - iOS, Android
- Wikiloc - iOS, Android
- HiiKER - iOS, Android
- Outdooractive - iOS, Android
- onX Backcountry - iOS, Android
- Trailforks - iOS, Android
- Footpath Route Planner - iOS, Android
- OS Maps - iOS, Android
- Topo GPS - iOS, Android
- MapOut - iOS
- Locus Map - Android
- OsmAnd - iOS, Android
- Organic Maps - iOS, Android
- MAPS.ME - iOS, Android
- Google Maps - iOS, Android
- Google Earth - iOS, Android
- Garmin Explore - iOS, Android
- National Park Service - iOS, Android
- WTA Trailblazer - iOS, Android
- Peakbagger - iOS, Android
- PeakFinder - iOS, Android
- PeakVisor - iOS, Android
- Spyglass - iOS, Android
- Cairn - iOS, Android
- Strava - iOS, Android
- Relive - iOS, Android
- Recreation.gov - iOS, Android
- Windy.com - iOS, Android
- Avalanche Forecasts - iOS, Android
- Seek by iNaturalist - iOS, Android
- iNaturalist - iOS, Android
- Merlin Bird ID - iOS, Android
- PlantNet - iOS, Android
- Star Walk 2 Pro - iOS, Android
