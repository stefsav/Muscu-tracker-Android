# Garder les classes principales de Jetpack Compose / Material3 / Activity
-keep class androidx.compose.** { *; }
-keep class androidx.activity.ComponentActivity { *; }

# Garder Glance AppWidget (widgets d'accueil)
-keep class androidx.glance.** { *; }
-keep public class * extends androidx.glance.appwidget.GlanceAppWidget
-keep public class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver

# Garder les services, receivers et modèles Firebase / Auth / Messaging / Database
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep public class * extends com.google.firebase.messaging.FirebaseMessagingService
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver

# Garder les classes Garmin FIT SDK
-keep class com.garmin.fit.** { *; }

# Garder les classes de données et modèles de l'application
-keep class com.stefsav.muscutracker.** { *; }
