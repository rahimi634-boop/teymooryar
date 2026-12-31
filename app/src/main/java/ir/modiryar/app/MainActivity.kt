--- a/app/src/main/java/ir/modiryar/app/MainActivity.kt
+++ b/app/src/main/java/ir/modiryar/app/MainActivity.kt
@@
         root.addView(button("ثبت تراکنش", {
             val a = amount.text.toString().trim().toLongOrNull()
             val b = balance.text.toString().trim().toLongOrNull()
-            if (day.text.isBlank() || date.text.isBlank() || a == null || b == null) {
+            val parsedDate = runCatching {
+                JalaliDate.parse(date.text.toString().trim())
+            }.getOrNull()
+            if (day.text.isBlank() || parsedDate == null || a == null || b == null) {
                 Toast.makeText(this, "روز، تاریخ، مبلغ و مانده را درست وارد کنید.", Toast.LENGTH_LONG).show()
             } else {
-                db.insert(Tx(0, day.text.toString().trim(), date.text.toString().trim(), kind.selectedItem.toString(), person.text.toString().trim(), a, reason.text.toString().trim(), b))
+                db.insert(Tx(0, day.text.toString().trim(), JalaliDate.format(parsedDate), kind.selectedItem.toString(), person.text.toString().trim(), a, reason.text.toString().trim(), b))
                 Toast.makeText(this, "تراکنش ثبت شد", Toast.LENGTH_SHORT).show(); showFinance()
             }
         }), LinearLayout.LayoutParams(-1, dp(48)))
@@
     private fun todayBirthdayCount(): Int {
-        val now = android.icu.util.PersianCalendar()
-        val key = (now.get(android.icu.util.Calendar.MONTH)+1)*100 + now.get(android.icu.util.Calendar.DAY_OF_MONTH)
+        val now = JalaliDate.today()
+        val key = now.month * 100 + now.day
         return db.employees().count { (_,v) ->
-            val p = v[10].map { c -> if (c in '۰'..'۹') ('0'.code+c.code-'۰'.code).toChar() else c }.joinToString("").split('/')
-            p.size == 3 && p[1].toIntOrNull()?.let { m -> p[2].toIntOrNull()?.let { d -> m*100+d==key } } == true
+            runCatching { JalaliDate.parse(v[10]) }.getOrNull()
+                ?.let { it.month * 100 + it.day == key } == true
         }
     }
