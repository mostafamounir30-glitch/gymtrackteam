
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:gym/themes/color.dart';

class Exercise {
  String name;
  int sets;
  int reps;

  Exercise({this.name = '', this.sets = 3, this.reps = 10});
}

class PlanDay {
  String name;
  String? weekday;
  List<Exercise> exercises = [Exercise()];

  PlanDay({this.name = ''});
}

class WorkoutPlanPage extends StatefulWidget {
  final Future<void> Function(String, List<PlanDay>)? onSaved;

  const WorkoutPlanPage({super.key, this.onSaved});

  @override
  State<WorkoutPlanPage> createState() => _WorkoutPlanPageState();
}

class _WorkoutPlanPageState extends State<WorkoutPlanPage> {
  final planName = TextEditingController();

  final weekdays = ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri'];

  List<PlanDay> days = List.generate(3, (_) => PlanDay());

  void changeDays(int count) {
    setState(() {
      while (days.length < count) {
        days.add(PlanDay());
      }

      days = days.take(count).toList();
    });
  }

  void usePPL() {
    setState(() {
      planName.text = 'Push / Pull / Legs';
      days = [
        PlanDay(name: 'Push'),
        PlanDay(name: 'Pull'),
        PlanDay(name: 'Legs'),
      ];
    });
  }

  void showMessage(String message) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(message)),
    );
  }

  bool saving = false;

  Future<bool> savePlan() async {
    if (saving) return false;
    if (planName.text.trim().isEmpty) {
      showMessage('Enter the plan name');
      return false;
    }

    for (int i = 0; i < days.length; i++) {
      if (days[i].name.trim().isEmpty || days[i].weekday == null) {
        showMessage('Fill the name and weekday for Day ${i + 1}');
        return false;
      }

      if (!days[i].exercises.any((e) => e.name.trim().isNotEmpty)) {
        showMessage('Add an exercise to Day ${i + 1}');
        return false;
      }
    }

    for (var day in days) {
      day.exercises.removeWhere((e) => e.name.trim().isEmpty);
    }

    if (days.map((d) => d.weekday).toSet().length != days.length) {
      showMessage('Each day needs a different weekday');
      return false;
    }

    saving = true;
    try {
      await widget.onSaved?.call(planName.text.trim(), days);
      if (mounted) showMessage('Plan saved');
      return true;
    } on PlatformException catch (e) {
      if (mounted) showMessage(e.message ?? 'Could not save the plan');
      return false;
    } finally {
      saving = false;
    }
  }

  // Saves a filled form, then returns to the Kotlin home screen to start training.
  Future<void> goToStart() async {
    if (planName.text.trim().isNotEmpty && !await savePlan()) return;
    await SystemNavigator.pop();
  }

  InputDecoration decoration(String hint) {
    return InputDecoration(
      hintText: hint,
      hintStyle: const TextStyle(color: AppColors.textSecondary),
      filled: true,
      fillColor: AppColors.setupField,
      isDense: true,
      contentPadding: const EdgeInsets.all(14),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(12),
        borderSide: BorderSide.none,
      ),
    );
  }

  Widget textField(String value, String hint, Function(String) onChanged,
      {bool number = false}) {
    return TextFormField(
      initialValue: value,
      onChanged: onChanged,
      keyboardType: number ? TextInputType.number : TextInputType.text,
      textAlign: number ? TextAlign.center : TextAlign.start,
      style: const TextStyle(color: AppColors.textPrimary),
      decoration: decoration(hint),
    );
  }

  Widget chip(String text, bool selected, VoidCallback onTap) {
    return ChoiceChip(
      label: Text(text),
      selected: selected,
      showCheckmark: false,
      backgroundColor: Colors.white,
      selectedColor: AppColors.primary,
      side: BorderSide.none,
      labelStyle: const TextStyle(
        color: Colors.black,
        fontWeight: FontWeight.w700,
      ),
      onSelected: (_) => onTap(),
    );
  }

  Widget exerciseRow(PlanDay day, Exercise exercise) {
    return Row(
      children: [
        Expanded(
          child: textField(
            exercise.name,
            'Exercise name',
            (v) => exercise.name = v,
          ),
        ),
        const SizedBox(width: 6),
        SizedBox(
          width: 50,
          child: textField(
            '${exercise.sets}',
            'Sets',
            (v) => exercise.sets = int.tryParse(v) ?? 3,
            number: true,
          ),
        ),
        const SizedBox(width: 6),
        SizedBox(
          width: 50,
          child: textField(
            '${exercise.reps}',
            'Reps',
            (v) => exercise.reps = int.tryParse(v) ?? 10,
            number: true,
          ),
        ),
        IconButton(
          onPressed: () {
            setState(() {
              day.exercises.remove(exercise);
            });
          },
          icon: const Icon(
            Icons.delete_outline,
            color: AppColors.danger,
          ),
        ),
      ],
    );
  }

  Widget dayCard(int index, PlanDay day) {
    return Container(
      key: ObjectKey(day),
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
            'Day ${index + 1}',
            style: const TextStyle(
              color: AppColors.primary,
              fontWeight: FontWeight.bold,
            ),
          ),
          const SizedBox(height: 8),

          textField(
            day.name,
            'Day name (Push, Pull, Legs...)',
            (v) => day.name = v,
          ),

          const SizedBox(height: 10),

          Wrap(
            spacing: 6,
            children: [
              for (var w in weekdays)
                chip(
                  w,
                  day.weekday == w,
                  () => setState(() => day.weekday = w),
                ),
            ],
          ),

          const SizedBox(height: 14),

          const Text(
            'Exercises',
            style: TextStyle(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w600,
            ),
          ),

          const SizedBox(height: 8),

          for (var exercise in day.exercises)
            Padding(
              key: ObjectKey(exercise),
              padding: const EdgeInsets.only(bottom: 8),
              child: exerciseRow(day, exercise),
            ),

          TextButton.icon(
            onPressed: () {
              setState(() {
                day.exercises.add(Exercise());
              });
            },
            icon: const Icon(Icons.add, color: AppColors.primary),
            label: const Text(
              'Add Exercise',
              style: TextStyle(color: AppColors.primary),
            ),
          ),
        ],
      ),
    );
  }

  @override
  void dispose() {
    planName.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,

      appBar: AppBar(
        backgroundColor: AppColors.background,
        foregroundColor: AppColors.textPrimary,
        title: const Text('Workout Plan'),
      ),

      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          TextField(
            controller: planName,
            style: const TextStyle(color: AppColors.textPrimary),
            decoration: decoration('Plan name (e.g. Push / Pull / Legs)'),
          ),

          TextButton(
            onPressed: usePPL,
            child: const Text(
              'Use Push / Pull / Legs',
              style: TextStyle(color: AppColors.primary),
            ),
          ),

          const Text(
            'Training days per week',
            style: TextStyle(color: AppColors.textSecondary),
          ),

          const SizedBox(height: 8),

          Wrap(
            spacing: 8,
            children: [
              for (int i = 1; i <= 7; i++)
                chip(
                  '$i',
                  days.length == i,
                  () => changeDays(i),
                ),
            ],
          ),

          const SizedBox(height: 16),

          for (int i = 0; i < days.length; i++)
            dayCard(i, days[i]),
        ],
      ),

      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(20),
          child: Row(mainAxisAlignment: MainAxisAlignment.spaceAround,
            children: [
              ElevatedButton(
                onPressed: savePlan,
                style: ElevatedButton.styleFrom(
                  backgroundColor: AppColors.primary,
                  foregroundColor: Colors.black,
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(26),
                  ),
                ),
                child: const Text(
                  'Save Plan',
                  style: TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              ElevatedButton(
                onPressed: goToStart,
                style: ElevatedButton.styleFrom(
                  backgroundColor: AppColors.primary,
                  foregroundColor: Colors.black,
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(26),
                  ),
                ),
                child: const Text(
                  'Go To Start',
                  style: TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
