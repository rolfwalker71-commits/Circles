package ch.rolfwalker.circle.core

import ch.rolfwalker.circle.tracking.Fix
import ch.rolfwalker.circle.tracking.MotionDetector

/** The favourite a position lies in; the nearest one if several overlap. */
fun placeAt(position: Position, places: List<Place>): Place? = places
    .map { it to MotionDetector.distance(Fix(0, position.lat, position.lon, 0f, null), Fix(0, it.lat, it.lon, 0f, null)) }
    .filter { (place, distance) -> distance <= place.radius }
    .minByOrNull { it.second }?.first
