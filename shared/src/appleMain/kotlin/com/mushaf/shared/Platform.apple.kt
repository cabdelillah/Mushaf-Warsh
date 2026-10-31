package com.mushaf.shared

import platform.Foundation.NSProcessInfo

actual fun platformName(): String =
    "Apple " + NSProcessInfo.processInfo.operatingSystemVersionString
