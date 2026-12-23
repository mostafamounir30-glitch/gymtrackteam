import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:gym/themes/color.dart';

class HomePage extends StatelessWidget {
  final String userName;
  final double weightKg;
  final double heightCm;
  final int weeklyWorkouts;
  final int totalSessions;
  final String? todayWorkout; // لو null يبقى النهارده راحة
  final String? todayInfo; // مثال: "5 exercises · Plan: PPL"
  final String? lastWorkout; // مثال: "Pull Day · 52 min · 9,400 kg"
  final VoidCallback? onStartWorkout;
  final ValueChanged<int>? onTabSelected;

  const HomePage({
    super.key,
    required this.userName,
    required this.weightKg,
    required this.heightCm,
    this.weeklyWorkouts = 0,
    this.totalSessions = 0,
    this.todayWorkout,
    this.todayInfo,
    this.lastWorkout,
    this.onStartWorkout,
    this.onTabSelected,
  });

  String _fmt(double v) => v.toStringAsFixed(v % 1 == 0 ? 0 : 1);

  Widget _title(String text) => Padding(
    padding: const EdgeInsets.only(top: 20, bottom: 10),
    child: Text(
      text,
      style: const TextStyle(
        color: AppColors.textPrimary,
        fontSize: 17,
        fontWeight: FontWeight.bold,
      ),
    ),
  );

  Widget infocountiner(String label, String value) => Expanded(
    child: Container(
      margin: const EdgeInsets.only(right: 5, left: 5),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: AppColors.card,
        borderRadius: BorderRadius.circular(14),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: const TextStyle(
              color: AppColors.textSecondary,
              fontSize: 12,
            ),
          ),
          const SizedBox(height: 4),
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

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(20),
          children: [
            Text(
              'Welcome back, $userName',
              style: const TextStyle(
                color: AppColors.textPrimary,
                fontSize: 26,
                fontWeight: FontWeight.bold,
              ),
            ),
            const SizedBox(height: 4),
            const Text(
              'Ready for your next workout?',
              style: TextStyle(color: AppColors.textSecondary),
            ),
            const SizedBox(height: 16),
            _title('Your Profile'),
            Row(
              children: [
                infocountiner('Weight', '${_fmt(weightKg)} kg'),
                infocountiner('Height', '${_fmt(heightCm)} cm'),
              ],
            ),
            _title('Your Activity'),
            Row(
              children: [
                infocountiner('This week', '$weeklyWorkouts'),
                infocountiner('Total sessions', '$totalSessions'),
              ],
            ),
            _title('Last Workout'),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: AppColors.card,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Text(
                lastWorkout ?? 'No completed workouts yet.',
                style: const TextStyle(color: AppColors.textPrimary),
              ),
            ),
            SizedBox(height: 20),
            Text(
              "AI ASSISTANT",
              style: TextStyle(color: AppColors.primary, fontSize: 24),
            ),
            SizedBox(height: 20),
            MaterialButton(
              // The AI coach lives on the Kotlin home screen.
              onPressed: () => SystemNavigator.pop(),
              child: Container(
                decoration: BoxDecoration(
                  color: Colors.black,
                  borderRadius: BorderRadius.circular(16),
                ),
                child: ListTile(
                  title: Text(
                    "GYM Track Coach",
                    style: TextStyle(color: AppColors.textPrimary),
                  ),
                  subtitle: Text(
                    "ask about your plane and progress or let the ai create and edit plans",
                  ),
                  trailing: Icon(
                    Icons.arrow_forward_ios,
                    color: AppColors.textPrimary,
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
      
    );
  }
}
