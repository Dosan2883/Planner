# Keep Planner home screen AppWidget providers instantiated by Android framework
-keep class com.example.planner.features.widgets.** extends android.appwidget.AppWidgetProvider { *; }

# Keep ZXing barcode scanner classes
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
