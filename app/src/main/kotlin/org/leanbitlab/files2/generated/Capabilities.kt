// @generated spec-hash:35117020e306097cc785ef19629c3c0ee76799aca4c7dc9922b247d7dbf6027a DO NOT EDIT
package org.leanbitlab.files2.generated

import android.os.Build

enum class StorageMode { ALL_FILES, SAF_TREE, APP_SCOPED }

object Capabilities {
    const val MIN_SDK: Int = 23
    const val COMPILE_SDK: Int = 36
    const val TARGET_SDK: Int = 36
    const val PREVIEW_SDK: Int = 37
    const val PERMISSION_ACCESS_LOCAL_NETWORK: String = "android.permission.ACCESS_LOCAL_NETWORK"
    const val PERMISSION_MANAGE_EXTERNAL_STORAGE: String = "android.permission.MANAGE_EXTERNAL_STORAGE"

    fun sdkIntFull(): Int =
        if (Build.VERSION.SDK_INT >= 36) Build.VERSION.SDK_INT_FULL else Build.VERSION.SDK_INT * 100000

    fun hasProfileInstaller(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 24
    fun hasCriticalNative(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 26
    fun hasHardwareBitmaps(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 26
    fun hasVibrationEffect(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 26
    fun hasNativeBaselineProfiles(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 28
    fun hasImageDecoder(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 28
    fun hasLegacyExternalStorageFlag(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 29
    fun hasManageExternalStorage(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 30
    fun hasSurfaceSetFrameRate(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 30
    fun hasGranularMediaPerms(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 33
    fun hasPredictiveBack(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 33
    fun hasPublicCriticalNativeSdk(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 34
    fun enforcesEdgeToEdge(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 35
    fun usesSdkIntFull(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 36
    fun requiresAccessLocalNetwork(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 37
    fun universal16KbPageSize(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 37
}
