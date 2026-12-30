# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve line numbers for crash stack traces while hiding original source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Enums in com.example.preferences are persisted by .name and restored via valueOf()
# in SharedPreferences (ReaderPreferences.kt) and portable backups (BackupManager.kt).
-keep enum com.example.preferences.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final <fields>;
}

# ViewModels instantiated reflectively by ViewModelProvider / AndroidViewModelFactory.
-keepclassmembers class com.example.viewmodel.** extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class com.example.viewmodel.** extends androidx.lifecycle.ViewModel {
    public <init>();
}

# Room database and generated implementation loaded reflectively by Room.databaseBuilder().
-keep class com.example.data.AppDatabase
-keep class com.example.data.AppDatabase_Impl {
    <init>();
}

