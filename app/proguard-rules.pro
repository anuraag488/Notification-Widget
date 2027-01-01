# Preserve line numbers for readable crash reports
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod

# Keep app components, widget providers, and system-bound services
-keep class com.anu.dashboardwidget.DashboardWidgetApp { *; }
-keep class com.anu.dashboardwidget.MainActivity { *; }
-keep class com.anu.dashboardwidget.WidgetConfigActivity { *; }
-keep class com.anu.dashboardwidget.RulesActivity { *; }
-keep class com.anu.dashboardwidget.HistoryActivity { *; }
-keep class com.anu.dashboardwidget.DirectReplyActivity { *; }
-keep class com.anu.dashboardwidget.service.DashboardNotificationListenerService { *; }
-keep class com.anu.dashboardwidget.widget.DashboardWidgetProvider { *; }
-keep class com.anu.dashboardwidget.widget.DashboardWidgetService { *; }
-keep class com.anu.dashboardwidget.widget.WeatherRefreshJobService { *; }
