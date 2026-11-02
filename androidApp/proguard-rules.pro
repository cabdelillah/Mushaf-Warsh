# R8 rules for the release build. The libraries in use (Compose, Media3, SQLDelight, coroutines)
# ship their own consumer rules; nothing in the app is reached by reflection.

# Keep line numbers in crash reports readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
