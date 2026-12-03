# kotlinx.serialization: las clases @Serializable guardan su serializador generado
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room crea las bases de datos por reflexión (<Nombre>_Impl). WorkManager trae la suya
# (WorkDatabase_Impl): si R8 la renombra o quita, la app se cierra al abrir.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.** extends androidx.room.RoomDatabase { *; }
