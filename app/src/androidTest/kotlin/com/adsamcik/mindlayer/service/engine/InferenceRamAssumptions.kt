package com.adsamcik.mindlayer.service.engine

import android.app.ActivityManager
import android.content.Context
import org.junit.Assume.assumeTrue

internal fun assumeInferenceRamFloor(context: Context) {
    assumeTrue(
        "Real AI inference requires 8 GB of Android kernel-reported total RAM.",
        MemoryBudget.deviceMeetsInferenceRamFloor(context.getSystemService(ActivityManager::class.java)),
    )
}
