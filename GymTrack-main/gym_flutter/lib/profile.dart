import 'package:flutter/material.dart';
import 'package:gym/themes/color.dart';

class ProfilePage extends StatelessWidget {
  final String name;
  final int age;
  final double weightKg;
  final double heightCm;
  final List<String> trainingDays; // مثال: ['Sat', 'Mon', 'Wed']
  final VoidCallback? onEdit;

  const ProfilePage({
    super.key,
    required this.name,
    required this.age,
    required this.weightKg,
    required this.heightCm,
    required this.trainingDays,
    this.onEdit,
  });

  // كارت صغير فيه عنوان وقيمة (بنستخدمه 4 مرات)
  Widget infoCard(String label, String value) {
    return Expanded(
      child: Container(
        margin: const EdgeInsets.all(5),
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: AppColors.card,
          borderRadius: BorderRadius.circular(14),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: const TextStyle(color: AppColors.textSecondary),
            ),
            const SizedBox(height: 6),
            Text(
              value,
              style: const TextStyle(
                color: AppColors.primary,
                fontSize: 24,
                fontWeight: FontWeight.bold,
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(20),
          children: [
            const Text(
              'Your Profile',
              style: TextStyle(
                color: AppColors.textPrimary,
                fontSize: 28,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              name,
              style: const TextStyle(
                color: AppColors.primary,
                fontSize: 20,
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 20),

            // الصف الأول: الوزن والطول
            Row(
              children: [
                infoCard('Weight', '$weightKg kg'),
                infoCard('Height', '$heightCm cm'),
              ],
            ),

            // الصف التاني: السن وعدد الأيام
            Row(
              children: [
                infoCard('Age', '$age years'),
                infoCard('Days / Week', '${trainingDays.length}'),
              ],
            ),
            const SizedBox(height: 20),

            // أيام التمرين
            const Text(
              'Training Days',
              style: TextStyle(
                color: AppColors.textPrimary,
                fontSize: 17,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 10),
            Container(
              padding: const EdgeInsets.all(16),
              decoration: BoxDecoration(
                color: AppColors.card,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Text(
                trainingDays.join('  •  '),
                style: const TextStyle(
                  color: AppColors.textPrimary,
                  fontSize: 16,
                ),
              ),
            ),
            const SizedBox(height: 30),

            // زرار التعديل
            SizedBox(
              height: 52,
              child: ElevatedButton(
                onPressed: onEdit,
                style: ElevatedButton.styleFrom(
                  backgroundColor: AppColors.primary,
                  foregroundColor: Colors.black,
                ),
                child: const Text('Edit Profile'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
