import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:gym/homepage.dart';
import 'package:gym/myplan.dart';
import 'package:gym/profile.dart';
import 'package:gym/profileSetup.dart';
import 'package:gym/themes/color.dart';
import 'package:gym/workoutplan.dart';

/// Talks to the Kotlin app, which owns the database.
const db = MethodChannel('gymtrack/db');

class Mainpage extends StatefulWidget {
  const Mainpage({super.key});

  @override
  State<Mainpage> createState() => _MainpageState();
}

class _MainpageState extends State<Mainpage> {
  int selectedIndex = 0;
  Map<String, dynamic>? data;
  String? error;

  @override
  void initState() {
    super.initState();
    load();
  }

  Future<void> load() async {
    try {
      final result = await db.invokeMapMethod<String, dynamic>('load');
      if (mounted) setState(() => data = result);
    } catch (e) {
      if (mounted) setState(() => error = '$e');
    }
  }

  Future<void> savePlan(String name, List<PlanDay> days) async {
    await db.invokeMethod('savePlan', {
      'name': name,
      'days': [
        for (final day in days)
          {
            'name': day.name,
            'weekday': day.weekday,
            'exercises': [
              for (final e in day.exercises)
                {'name': e.name, 'sets': e.sets, 'reps': e.reps},
            ],
          },
      ],
    });
    await load();
  }

  Future<void> editProfile() async {
    final profile = await Navigator.push<ProfileData>(
      context,
      MaterialPageRoute(builder: (_) => const ProfileSetupPage()),
    );
    if (profile == null) return;
    await db.invokeMethod('saveProfile', {
      'name': profile.name,
      'age': profile.age,
      'weightKg': profile.weightKg,
      'heightCm': profile.heightCm,
    });
    await load();
  }

  double number(dynamic value) => (value as num?)?.toDouble() ?? 0;

  @override
  Widget build(BuildContext context) {
    if (data == null) {
      return Scaffold(
        backgroundColor: AppColors.background,
        body: Center(
          child: error == null
              ? const CircularProgressIndicator()
              : Text(error!, style: const TextStyle(color: AppColors.textPrimary)),
        ),
      );
    }

    final profile = data!['profile'] as Map?;
    final name = profile?['name'] as String? ?? 'Athlete';
    final plans = (data!['plans'] as List).cast<Map>();
    final days = [
      for (final plan in plans)
        for (final day in plan['days'] as List)
          Map<String, dynamic>.from(day as Map),
    ];

    final pages = <Widget>[
      HomePage(
        userName: name,
        weightKg: number(profile?['weightKg']),
        heightCm: number(profile?['heightCm']),
        weeklyWorkouts: data!['weekly'] as int,
        totalSessions: data!['total'] as int,
        lastWorkout: data!['last'] as String?,
      ),
      WorkoutPlanPage(onSaved: savePlan),
      MyPlanPage(
        planName: plans.isEmpty
            ? 'No plans yet'
            : plans.map((p) => p['name']).join(' · '),
        days: days,
      ),
      ProfilePage(
        name: name,
        age: (profile?['age'] as int?) ?? 0,
        weightKg: number(profile?['weightKg']),
        heightCm: number(profile?['heightCm']),
        trainingDays: days.map((d) => d['weekday'] as String).toSet().toList(),
        onEdit: editProfile,
      ),
    ];

    return Scaffold(
      body: pages[selectedIndex],
      bottomNavigationBar: BottomNavigationBar(
        type: BottomNavigationBarType.fixed,
        currentIndex: selectedIndex,
        selectedItemColor: AppColors.primary,
        backgroundColor: AppColors.background,
        unselectedItemColor: AppColors.textPrimary,
        onTap: (index) => setState(() => selectedIndex = index),
        items: const [
          BottomNavigationBarItem(icon: Icon(Icons.home), label: 'Home'),
          BottomNavigationBarItem(icon: Icon(Icons.search), label: 'Work out plan'),
          BottomNavigationBarItem(icon: Icon(Icons.sports_martial_arts), label: 'Plan'),
          BottomNavigationBarItem(icon: Icon(Icons.person), label: 'Profile'),
        ],
      ),
    );
  }
}
