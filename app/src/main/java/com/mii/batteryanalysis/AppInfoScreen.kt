package com.mii.batteryanalysis

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection

@Composable
fun AppInfoScreen(onBack: () -> Unit) {
    val packageInfo = rememberAppPackageInfo()
    val versionName = packageInfo.first
    val versionCode = packageInfo.second

    val navy = Color(0xFF0B2545)
    val blue = Color(0xFF134074)
    val pageBackground = Color(0xFFF4F7FB)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBackground)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(navy)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "رجوع",
                        tint = Color.White
                    )
                }
                Text(
                    text = "عن التطبيق",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = blue,
                            modifier = Modifier.height(58.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "MII – تحليل البطاريات",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = navy
                        )
                        Text(
                            text = "MII – Battery Analysis",
                            fontSize = 13.sp,
                            color = Color.Gray
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "تطبيق هندسي لتحليل بيانات البطاريات وتقدير جهد أطرافها أثناء الشحن والتفريغ.",
                            fontSize = 14.sp,
                            color = Color(0xFF374151),
                            lineHeight = 23.sp
                        )
                    }
                }

                InfoCard(title = "معلومات التطبيق") {
                    InfoRow("إصدار التطبيق", versionName)
                    InfoRow("رقم البناء", versionCode)
                    InfoRow("مجال التطبيق", "تحليل البطاريات وتقدير الجهد")
                    InfoRow("لغة الواجهة", "العربية")
                }

                InfoCard(title = "الفكرة العلمية") {
                    Text(
                        text = "يعتمد نموذج MII على تقدير الجهد باستخدام مفهوم المقاومة الفعّالة المتغيرة، مع مراعاة تأثير التيار ودرجة الحرارة وفق معاملات المعايرة المحددة للبطارية.",
                        color = Color(0xFF374151),
                        fontSize = 14.sp,
                        lineHeight = 23.sp
                    )
                }

                InfoCard(title = "التطوير والبحث") {
                    InfoRow("إعداد وتطوير", "رزق يحيى فضل")
                    InfoRow("الصفة", "باحث مستقل")
                    InfoRow("بلد التطوير", "اليمن")
                }

                InfoCard(title = "تنبيه مهم") {
                    Text(
                        text = "نتائج التطبيق تقديرية وتعتمد على دقة القياسات والمدخلات ومعايرة البطارية. لا يُعد التطبيق بديلاً عن نظام إدارة البطارية (BMS)، أو دوائر الحماية، أو أجهزة القياس المعتمدة.",
                        color = Color(0xFF374151),
                        fontSize = 13.sp,
                        lineHeight = 22.sp
                    )
                }

                Text(
                    text = "MII – Battery Analysis  |  تطوير وبحث مستقل",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    color = Color.Gray,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = Color(0xFF134074),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.Gray,
            fontSize = 13.sp
        )
        Text(
            text = value,
            color = Color(0xFF0B2545),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun rememberAppPackageInfo(): Pair<String, String> {
    val context = LocalContext.current
    return remember(context) {
        try {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode.toString()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toString()
            }
            (info.versionName ?: "غير محدد") to code
        } catch (_: Exception) {
            "غير محدد" to "غير محدد"
        }
    }
}
