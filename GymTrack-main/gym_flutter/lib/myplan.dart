import 'package:flutter/material.dart';
import 'package:gym/themes/color.dart';

class MyPlanPage extends StatelessWidget {
  final String planName;

  // كل يوم عبارة عن Map فيها: name و weekday و exercises
  final List<Map<String, dynamic>> days;

  const MyPlanPage({super.key, required this.planName, required this.days});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,
      appBar: AppBar(
        backgroundColor: AppColors.background,
        foregroundColor: AppColors.textPrimary,
        title: const Text('My Plan'),
      ),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          // اسم الجدول
          Text(
            planName,
            style: const TextStyle(
              color: AppColors.primary,
              fontSize: 24,
              fontWeight: FontWeight.bold,
            ),
          ),
          const SizedBox(height: 16),

          // كل يوم
          for (var day in days)
            Container(
              margin: const EdgeInsets.only(bottom: 14),
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: AppColors.card,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    '${day['name']} (${day['weekday']})',
                    style: const TextStyle(
                      color: AppColors.textPrimary,
                      fontSize: 18,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                  const SizedBox(height: 8),

                  // التمارين
                  for (var e in day['exercises'])
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Text(
                        '${e['name']}  -  ${e['sets']} x ${e['reps']}',
                        style: const TextStyle(color: AppColors.textSecondary),
                      ),
                    ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}
