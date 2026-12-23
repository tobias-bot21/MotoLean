# Keep data classes / JSON helpers safe if minification is ever enabled
-keepattributes *Annotation*
-keepclassmembers class de.motolean.pro.model.** { *; }
