import 'package:flutter/material.dart';

class AppColors {
  AppColors._();

  // ── Main app (Home, Workouts, Progress, Profile, Coach)
  static const Color background   = Color(0xFF151515); // خلفية الشاشات
  static const Color card         = Color(0xFF222222); // الكروت
  static const Color cardElevated = Color(0xFF2B2B2B); // كروت داخل كروت (أيام الخطة)
  static const Color primary      = Color(0xFFFF8A00); // البرتقالي الأساسي
  static const Color onPrimary    = Color(0xFF000000); // نص الأزرار البرتقالي

  // ── Onboarding & Profile Setup
  static const Color setupBackground = Color(0xFF000000); // الخلفية السودا
  static const Color setupField      = Color(0xFF141D1C); // الحقول والكروت (أخضر غامق)
  static const Color setupPrimary    = Color(0xFFFF9700); // برتقالي شاشات الإعداد

  // ── Text
  static const Color textPrimary   = Color(0xFFFFFFFF);
  static const Color textSecondary = Color(0xFFB0B0B0); // الكلام الرمادي الصغير

  // ── Status
  static const Color danger = Color(0xFFFF6A6A); // زرار الحذف
}