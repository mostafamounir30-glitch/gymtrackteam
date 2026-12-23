import 'package:flutter/material.dart';
import 'package:gym/themes/color.dart';


Widget splashscreens(String icon , String text1 , String text2){
  return Scaffold(
      backgroundColor: AppColors.background,
      body: Container(
        margin: EdgeInsets.all(16),
        
        child: Column(
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text("IRON HOUSE", style: TextStyle(fontSize: 20 , color: AppColors.setupPrimary)),
                MaterialButton(
                  onPressed: () {},
                  child: Text(
                    "Skip",
                    style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold ,color: AppColors.textPrimary),
                  ),
                ),
              ],
            ),
            SizedBox(height: 100),
            Container(
              decoration: BoxDecoration(
                color: AppColors.card,
                borderRadius: BorderRadius.circular(16)
              ),
              alignment: Alignment.center,
              height: 300,
              width: double.infinity,
              
              child: Text("$icon", style: TextStyle(fontSize: 100)),
            ),
            SizedBox(height: 40,),
            Text("$text1" , style: TextStyle(color: AppColors.textPrimary , fontSize: 24),),
            SizedBox(height: 20,),
            Text(
              "$text2",style: TextStyle(color: AppColors.textSecondary ,fontSize: 20 ,),textAlign: TextAlign.center,
            ),
          ],
        ),
      ),
    );
}
final List<Map<String, String>> pages = [
  {
    "icon": "🏋️",
    "text1": "Welcome to Iron House",
    "text2": "Start your fitness journey with us and build a stronger version of yourself",
  },
  {
    "icon": "💪",
    "text1": "Build Your Strength",
    "text2": "Train harder every day and achieve your fitness goals",
  },
  {
    "icon": "🔥",
    "text1": "Stay Motivated",
    "text2": "Track your progress and become the best version of yourself",
  },
];