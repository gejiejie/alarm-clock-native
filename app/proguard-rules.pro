# 保留注解（Room / Compose 运行时读注解）
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Room 用 Class.forName("...AlarmDatabase_Impl") 反射实例化，别被删掉
-keep class com.example.alarmclock.data.**_Impl { *; }
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Compose / 协程自带的 consumer rules 够用，这里只压掉无关告警
-dontwarn kotlinx.coroutines.**
