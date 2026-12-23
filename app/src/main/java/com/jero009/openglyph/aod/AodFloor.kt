package com.jero009.openglyph.aod

// wp:a8-floor
/** WP-A8 AOD battery floor: the pure decision and the preference range clamp, shared by
 *  [com.jero009.openglyph.aod.AodGalleryToyService] and the Settings accessors. Both are pure
 *  (JVM tested in AodFloorTest); the Android battery read stays in the service. */

/** The AOD toy is forced off while the battery capacity is strictly below [floor]; at the
 *  floor it still renders. A floor of 0 (or negative) disables the feature entirely. */
internal fun aodForcedOff(floor: Int, capacity: Int) = floor > 0 && capacity < floor

/** The aod_battery_floor range: 0 (feature off) or up to 100. Clamped on both the read and the
 *  write path because backup restore writes raw values (same reasoning as volume_seconds). */
internal fun aodFloorClamped(v: Int) = v.coerceIn(0, 100)
// /wp:a8-floor
