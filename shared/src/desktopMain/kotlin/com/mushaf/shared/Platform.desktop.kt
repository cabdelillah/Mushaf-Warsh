package com.mushaf.shared

actual fun platformName(): String = "Desktop ${System.getProperty("os.name")}"
