# Release rules for BoundlessKMP. Libraries bring their own consumer rules; add app-specific keeps here.
# Only add a rule a library's own rules do not cover, and say which library and why. The R8 check that decides this is in
# docs/performance/runtime-checks.md.
#
# Checked again on the whole app (type safe routes, Navigation, Coil, Koin, DataStore, OkHttp 5): the consumer rules of
# kotlinx.serialization, navigation-common and coil-core cover them, every route keeps its Companion, serializer() and
# deserializer in the release dex, and no call in the dex points at a method that is missing. Nothing else is kept here.
#
# Checked again for the library slice, with no rule added. WorkManager 2.12.0 keeps the name of a ListenableWorker and its public
# constructor itself, so LibraryUpdateWorker is in the dex with the (Context, WorkerParameters) constructor WorkManager builds it
# with. Room 2.7.0, which WorkManager brings, keeps WorkDatabase_Impl and its constructor, and androidx.startup keeps its
# Initializers. All nine routes of the root graph keep their Companion, serializer() and descriptor. R8 printed no warning.

# quickjs-kt: libquickjs.so builds a com.dokar.quickjs.MemoryUsage from native code (QuickJs.getMemoryUsage), looking up
# its constructor by signature. The library's consumer rules keep QuickJs, QuickJsException and the three binding classes
# the native code names, but not this one, so R8 keeps the class name (it is in a native method descriptor) and strips its
# constructor and fields: the release dex holds an empty abstract class. Nothing calls it today. The rule is here so a later
# memory diagnostic does not crash a release build with NoSuchMethodError.
-keep class com.dokar.quickjs.MemoryUsage { *; }
