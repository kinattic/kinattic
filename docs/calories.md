# How calories are calculated

Every calorie figure for exercise in KinAttic, for every kind of activity: what is
measured, which formula is used, what the app assumes, and which study it comes
from. Where a number is the app's own choice and not from a study, this page says so.

The results are estimates, not medical advice. For one person and one workout they
can be well off. They are better for comparing your own weeks than for deciding to
the last calorie what to eat.

**Contents:** [In short](#in-short) · [Active calories](#active-calories-and-met) ·
[Your data](#what-the-app-uses-about-you) · [Heart rate](#calories-from-heart-rate) ·
[Gym](#gym-workouts) · [Gym exercises and MET](#gym-exercises-and-their-met) ·
[Trainer rides](#trainer-rides) · [Outdoor rides](#outdoor-rides) ·
[Runs](#runs-and-treadmill) · [By hand](#activities-logged-by-hand) ·
[Sport plugins](#sports-from-plugins) · [Band](#workouts-from-a-band-or-watch) ·
[The whole day](#the-whole-day) · [Known limits](#known-limits) ·
[Studies](#studies-and-sources)

## In short

The app uses the best data an activity has, in this order:

| Activity | 1st choice | 2nd choice | Otherwise |
| --- | --- | --- | --- |
| Gym workout | Heart rate, for the time it covers | | Exercise intensity (MET), weight and time |
| Trainer ride | Power | Heart rate | No active calories |
| Outdoor ride | Power meter | Heart rate | Speed, climbing and weight |
| Run or treadmill | Heart rate | | Speed, climbing and weight |
| Logged by hand | The calories you type | Heart rate from a band | MET, effort, weight and time |
| Sport plugin | The plugin's own formula, often heart rate first | | Often MET |
| Band or watch | The active calories it reports | Its average heart rate | Not counted |

Each workout gets **one** figure. When a strap, a band and the phone recorded it together, their
data is combined first and the calories are worked out once from the result, never added up.

Heart rate is only used when the [body profile](user-guide.md#goals--body) is
filled in, because the formula needs your sex, age and height as well as your weight.

## Active calories and MET

Your body burns energy all day, also at rest. The app counts that separately
([the whole day](#the-whole-day)), so a workout only gets the calories **on top of
resting**, called **active calories**:

```
active kcal = total kcal during the activity - resting kcal for the same time
```

A **MET** says how many times more than resting an activity takes. 1 MET is
sitting quietly, taken as 3.5 ml of oxygen per kg per minute, or about 1 kcal per
kg of body weight per hour [1]. So:

```
total kcal  = MET x weight (kg) x hours
active kcal = (MET - 1) x weight (kg) x hours
```

The MET values come from the Compendium of Physical Activities [1] [2], a list of
measured energy costs. Its authors say it does not give a precise figure for one
person.

## What the app uses about you

| Value | Where it comes from | If it is missing |
| --- | --- | --- |
| Weight | Your newest weigh-in, from any source. A gym workout uses the weight at its start | 75 kg for the gym (or its setting) and outdoor rides, 70 kg for runs, trainer rides (or the Ride setting) and activities logged by hand. |
| Sex, birth year, height | Food › Goals & body › Body profile | No calories from heart rate, and no resting burn |
| Resting heart rate | The newest one from a band or watch | 60 bpm |

Runs, outdoor rides and band workouts also need a weigh-in to use heart rate.

**Resting burn** is the Mifflin-St Jeor equation [3], made from measurements of 498
healthy adults:

```
men:   kcal per day = 10 x kg + 6.25 x cm - 5 x age + 5
women: kcal per day = 10 x kg + 6.25 x cm - 5 x age - 161
```

The examples on this page use a man of 80 kg, 180 cm and 35 years with a resting
heart rate of 60 bpm. His resting burn is 1,755 kcal a day, or 1.22 kcal a minute.

## Calories from heart rate

All activities share this calculation.

**1. While exercising**, the equation of Keytel and others [4], made from 115 people
who exercise regularly. The app uses the version that does not need your VO2max:

```
men:   kJ per min = -55.0969 + 0.6309 x bpm + 0.1988 x kg + 0.2017 x age
women: kJ per min = -20.4022 + 0.4472 x bpm - 0.1263 x kg + 0.0740 x age
kcal per min = kJ per min / 4.184
```

**2. At low heart rates** the equation does not fit, as it was measured during
exercise. It is used from 30 % of your heart rate reserve, and at least 90 bpm. Below
that, the burn goes down in a straight line and reaches your resting burn at your
resting heart rate. This part is the app's own choice.

```
highest heart rate = 208 - 0.7 x age                            [5]
starts at          = resting + 0.30 x (highest - resting), at least 90 bpm
```

**3. Active calories** are that minus your resting burn. For the example person the
equation starts at 97 bpm:

| Heart rate | Total kcal per minute | Active kcal per minute | Active kcal per hour |
| --- | --- | --- | --- |
| 60 | 1.2 | 0.0 | 0 |
| 90 | 5.9 | 4.6 | 279 |
| 120 | 10.4 | 9.2 | 552 |
| 140 | 13.4 | 12.2 | 733 |
| 160 | 16.4 | 15.2 | 914 |

**How readings are added up.** Each reading counts until the next one. If the next
one is more than 10 seconds later, that gap counts as "not covered" instead of
guessing. Paired sensors are saved once every 5 seconds, trainer rides once a
second. With two straps the app uses the mean when they are within 10 %, otherwise
the one closer to the value before; with three or more, the middle one.

**With a band.** A strap feels every beat, so a band only counts where no strap reported. The
two are never averaged. Bands save a value every few seconds up to once a minute. Two
of them up to 90 seconds apart are joined with a straight line, which fits because the burn also
rises in a straight line with the heart rate. A longer silence stays "not covered". The
90 seconds are the app's own choice.

**How good it is.** The equation explained 73 % of the differences between people in
the study. Heat, coffee, stress, tiredness and some medicines change your heart rate without
changing what you burn.

## Gym workouts

### Without heart rate

1. Every exercise has a MET ([list below](#gym-exercises-and-their-met)). These
   values describe normal training, **rest between sets included**.
2. Every ticked set claims **3 minutes** of the workout at its MET: the set plus its rest.
   A timed set, such as a plank or the rowing machine, claims its duration plus 1 minute.
3. Time that no set claims (long breaks, setting up) counts as standing quietly, 1.3 MET.
4. If the workout is shorter than all claims together, every set gets the same share
   of its claim.
5. Resting burn (1 MET for the whole workout) is taken off.

```
total kcal  = kg x (sum of MET x claimed hours + 1.3 x unclaimed hours)
active kcal = total kcal - kg x hours of the whole workout
```

**Shorter rests.** The same sets cost nearly the same energy when you rest less, so
each minute must count for more. In Haltom and others [6], 16 sets with 20 seconds of
rest took 13 minutes and 242 kcal, and with 60 seconds 23 minutes and 277 kcal, with an
hour of recovery included: 57 % of the time, 87 % of the energy. Farinatti and Castinheiras Neto [7]
found no difference in total energy between 1 and 3 minutes of rest. So when
a set takes less than 150 seconds with its rest, the app raises its MET:

```
MET used = 1 + (MET - 1) x (seconds per set / 150) ^ -0.75
```

This makes a set's active calories fall only with the fourth root of its time. The seconds per
set never count as less than 60, and the MET is never raised above 7.5 (hard
circuit training [1]). The studies give the direction; the exact curve, the 150 seconds and
the limits are the app's own choice. Timed sets are not changed.

**Example.** 15 sets, 80 kg: 3 bench press (6.0), 6 rows and overhead presses (5.0), 6 curls
and lateral raises (3.5).

| Workout time | Seconds per set | Active calories |
| --- | --- | --- |
| 60 min | 180, and 15 min standing | **222 kcal** |
| 45 min | 180 | **216 kcal** |
| 35 min | 140 | **177 kcal** |
| 20 min | 80 | **146 kcal** |

**What does not change the estimate:** the weight you lift, the number of
repetitions, and warm-ups you don't log. They are saved for your progress. The time runs
from start to finish; there is no pause.

### With heart rate

When a strap or a band covered at least 1 minute, [heart rate](#calories-from-heart-rate) is used for
the time it covered and the MET estimate for the rest:

```
active kcal = heart rate kcal + MET kcal x share of the workout not covered
```

Heart rate rises more than oxygen use when you strain against a weight, so this can
read high for heavy lifting. One study of eight light exercises (12 to 24 % of the
one-repetition maximum) found heart rate estimates off by about 0.4 kcal a minute on average
[8]; it did not test heavy sets, nor this app's equation.

## Gym exercises and their MET

Each exercise carries its own MET in the exercise pack (`exercises-standard.json`). The list
shows the values in use and which exercises have them. Exercises added later may not be listed
here, but they are calculated the same way.

The kcal per minute are active calories for 80 kg, counting the minutes a set claims, rest
included. For another weight, multiply by your kg and divide by 80.

- **MET 2.3** (1.7 kcal/min): Band Neck Extension; Isometric Neck Hold, Front and Back; Isometric Neck Hold, Sides. *Stretching (02101) [1], by likeness.*
- **MET 2.8** (2.4 kcal/min): Ball Inner Thigh Squeeze, Band Calf Press, Band External Rotation, Band Glute Kickback, Band Internal Rotation, Band Pull-apart, Band Shin Pull, Bird Dog, Bodyweight Calf Raise, Cable External Rotation, Cable Internal Rotation, Cable Y Raise, Calf Raise Hold, Clamshell, Cuban Press, Dead Bug, Dead Hang, Donkey Kick, Dumbbell Forearm Rotation, Dumbbell Scaption, Exercise Ball Back Extension, Fire Hydrant, Frog Pump, Hand Gripper, Heel Touches, Hip Hike, Hollow Body Hold, Kettlebell Arm Bar, Lying Neck Extension, Lying Neck Flexion, Neck Harness Extension, Neck Machine, Plank, Plate Pinch Hold, Prone Y Raise, Reverse Plank, Reverse Snow Angel, Scapular Pull-up, Scapular Push-up, Seated Band Hip Abduction, Side Plank, Side-Lying External Rotation, Side-Lying Inner Thigh Raise, Side-Lying Leg Raise, Single-Leg Calf Raise, Superman Hold, Tibialis Raise, Wall Sit. *Light calisthenics, which names the plank (02024) [1]. The others by likeness.*
- **MET 3.5** (3.3 kcal/min): Ab Crunch Machine, Arnold Press, Back Extension Machine, Band Chest Press, Band Curl, Band Deadlift, Band Face Pull, Band Front Raise, Band Glute Bridge, Band Good Morning, Band Hammer Curl, Band Hip Adduction, Band Lat Pulldown, Band Lateral Raise, Band Leg Curl, Band Leg Extension, Band Overhead Triceps Extension, Band Pallof Press, Band Pushdown, Band Reverse Fly, Band Shoulder Press, Band Shrug, Band Upright Row, Band Woodchop, Barbell Calf Raise, Barbell Curl, Barbell Reverse Wrist Curl, Barbell Seated Calf Raise, Barbell Shrug, Barbell Wrist Curl, Behind-the-Back Barbell Shrug, Behind-the-Back Wrist Curl, Behind-the-Body Cable Curl, Bent-Knee Cable Kickback, Biceps Curl Machine, Bottoms-Up Kettlebell Press, Cable Calf Raise, Cable Crossover, Cable Crunch, Cable Curl, Cable Front Raise, Cable Hip Abduction, Cable Hip Adduction, Cable Kickback, Cable Knee Raise, Cable Lateral Raise, Cable Lift (Low to High), Cable Preacher Curl, Cable Pull-Through, Cable Rear Delt Fly, Cable Reverse Crunch, Cable Reverse Curl, Cable Rope Hammer Curl, Cable Rope Rear Delt Row, Cable Rotation, Cable Shoulder Press, Cable Shrug, Cable Side Bend, Cable Triceps Kickback, Cable Upright Row, Cable Woodchop, Cable Wrist Curl, Chest Press, Chest-Supported Dumbbell Row, Chest-Supported T-Bar Row, Close-Grip EZ Bar Curl, Close-Grip Lat Pulldown, Concentration Curl, Cross-Body Hammer Curl, Decline Chest Press Machine, Dip Machine, Donkey Calf Raise Machine, Drag Curl, Dumbbell Curl, Dumbbell Fly, Dumbbell Hip Thrust, Dumbbell Kickback, Dumbbell Preacher Curl, Dumbbell Pullover, Dumbbell Reverse Curl, Dumbbell Shoulder Press, Dumbbell Shrug, Dumbbell Side Bend, Dumbbell Upright Row, EZ Bar Curl, EZ Bar Overhead Triceps Extension, EZ Bar Reverse Curl, Face Pull, Front Raise, Glute Kickback Machine, Hammer Curl, High Row Machine, Hip Abduction, Hip Adduction Machine, Incline Bench Dumbbell Row, Incline Cable Fly, Incline Chest Press Machine, Incline Dumbbell Curl, Incline Dumbbell Fly, Incline Dumbbell Shrug, Incline Hammer Curl, Kettlebell Curl, Kettlebell Halo, Kettlebell Overhead Triceps Extension, Kettlebell Pullover, Kettlebell Row, Kettlebell Shrug, Kneeling High Cable Row, Lat Pulldown, Lateral Band Walk, Lateral Raise, Lateral Raise Machine, Leg Curl, Leg Extension, Leg Press Calf Raise, Low to High Cable Fly, Lying Cable Triceps Extension, Lying Dumbbell Leg Curl, Lying Dumbbell Triceps Extension, Monster Walk, One-Arm Cable Crossover, One-Arm Cable Pushdown, One-Arm Cable Row, One-Arm Dumbbell Press, One-arm Dumbbell Row, One-Arm Lat Pulldown, One-Arm Overhead Triceps Extension, Overhead Barbell Shrug, Overhead Cable Curl, Overhead Cable Extension, Overhead Triceps Extension, Pallof Press, Pec Deck, Plate Front Raise, Plate Halo, Plate Reverse Curl, Plate Squeeze Press (Svend Press), Plate Steering Wheel, Preacher Curl, Preacher Curl Machine, Pullover Machine, Rear Delt Fly, Reverse Curl, Reverse Pec Deck, Reverse Wrist Curl, Reverse-Grip Pushdown, Rope Pushdown, Seated Band Row, Seated Cable Row, Seated Calf Raise, Seated Good Morning, Seated Leg Curl, Seated Rear Delt Raise, Seated Row Machine, Shoulder Press Machine, Shrug Machine, Single-Leg Dumbbell Calf Raise, Single-Leg Extension, Skull Crusher, Smith Machine Calf Raise, Smith Machine Shrug, Spider Curl, Standing Band Hip Abduction, Standing Cable Chest Press, Standing Cable Leg Curl, Standing Calf Raise, Standing Calf Raise Machine, Standing Leg Curl Machine, Straight-Arm Pulldown, Tate Press, Torso Rotation Machine, Trap Bar Shrug, Triceps Extension Machine, Triceps Pushdown, Underhand Lat Pulldown, Upright Row, V-Bar Pushdown, Wide-Grip Lat Pulldown, Wide-Grip Seated Cable Row, Wrist Curl, Wrist Roller, Zottman Curl. *Resistance training, several exercises, 8 to 15 repetitions (02054) [1].*
- **MET 3.8** (3.7 kcal/min): Ab Wheel Rollout, Assisted Pull-up, Back Extension, Band Squat, Band-Assisted Pull-up, Banded Push-up, Barbell Rollout, Bear Plank, Bench Dip, Bicycle Crunch, Bodyweight Lunge, Bodyweight Reverse Lunge, Bodyweight Squat, Bodyweight Step-up, Bodyweight Triceps Extension, Captain's Chair Knee Raise, Copenhagen Plank, Cossack Squat, Crunch, Curtsy Lunge, Decline Push-up, Decline Sit-up, Diamond Push-up, Dumbbell Russian Twist, Exercise Ball Crunch, Exercise Ball Glute Bridge, Exercise Ball Knee Tuck, Exercise Ball Leg Curl, Exercise Ball Pass, Exercise Ball Plank, Exercise Ball Wall Squat, Flutter Kicks, Glute Bridge, Glute-Ham Raise, Hamstring Walkout, Hanging Knee Raise, Hanging Leg Raise, Hanging Oblique Knee Raise, Inchworm, Incline Push-up, Inverted Row, Kettlebell Around the Body, Kettlebell Plank Drag, Kettlebell Russian Twist, Kettlebell Windmill, Knee Push-up, L-sit, Landmine Rotation, Lateral Lunge, Lying Leg Raise, Lying Windshield Wipers, Medicine Ball Russian Twist, Negative Pull-up, Nordic Curl, Oblique Crunch, Pike Push-up, Plank Shoulder Taps, Plank Up-Down, Plate Twist, Push-up, Reverse Crunch, Reverse Hyperextension, Ring Support Hold, Russian Twist, Scissor Kicks, Side Plank Hip Dip, Single-Leg Glute Bridge, Single-Leg Hip Thrust, Sissy Squat, Sit-up, Sliding Leg Curl, Split Squat, Star Side Plank, Stir the Pot, Suspension Biceps Curl, Suspension Chest Fly, Suspension Knee Tuck, Suspension Leg Curl, Suspension Row, Suspension Split Squat, Suspension Triceps Extension, Suspension Y Fly, Towel Hang, Tuck Crunch, V-up, Wall Handstand Hold, Wide Push-up. *Moderate calisthenics: push-ups, sit-ups, lunges (02022) [1].*
- **MET 5.0** (5.3 kcal/min): Assisted Pistol Squat, Barbell Floor Press, Barbell Glute Bridge, Barbell Split Squat, Barbell Step-up, Belt Squat, Bent-over Row, Box Step-over, Bulgarian Split Squat, Cable Romanian Deadlift, Cable Squat, Close-grip Bench Press, Crab Walk, Decline Dumbbell Press, Double Kettlebell Front Squat, Double Kettlebell Press, Duck Walk, Dumbbell Bench Press, Dumbbell Curtsy Lunge, Dumbbell Deadlift, Dumbbell Floor Press, Dumbbell Front Squat, Dumbbell Lateral Lunge, Dumbbell Lunge, Dumbbell Romanian Deadlift, Dumbbell Squat, Dumbbell Squeeze Press, Elliptical Trainer, Farmer's Carry, Goblet Squat, Good Morning, Hack Squat Machine, Hip Thrust, Hip Thrust Machine, Incline Dumbbell Press, JM Press, Kettlebell Deadlift, Kettlebell Farmer's Carry, Kettlebell Figure 8, Kettlebell Floor Press, Kettlebell Goblet Squat, Kettlebell Gorilla Row, Kettlebell Lateral Lunge, Kettlebell Lunge Pass-Through, Kettlebell Overhead Squat, Kettlebell Press, Kettlebell Rack Carry, Kettlebell Rack Lunge, Kettlebell Renegade Row, Kettlebell Seesaw Press, Kettlebell Single-Leg Deadlift, Kettlebell Split Squat, Kettlebell Step-up, Kettlebell Suitcase Deadlift, Kettlebell Sumo Squat, Landmine Press, Landmine Reverse Lunge, Landmine Squat, Lateral Dumbbell Step-up, Leg Press, Meadows Row, Narrow-Stance Leg Press, Neutral-Grip Dumbbell Press, One-Arm Dumbbell Bench Press, One-Arm Landmine Row, Overhead Carry, Overhead Press, Pendlay Row, Pendulum Squat Machine, Recumbent Bike, Renegade Row, Reverse Lunge, Romanian Deadlift, Sandbag Bear Hug Squat, Sandbag Carry, Seal Row, Seated Barbell Press, Single-Leg Press, Single-Leg Romanian Deadlift, Sled Row, Smith Machine Bench Press, Smith Machine Close-Grip Press, Smith Machine Hip Thrust, Smith Machine Incline Press, Smith Machine Romanian Deadlift, Smith Machine Row, Smith Machine Shoulder Press, Smith Machine Split Squat, Smith Machine Squat, Step-up, Stiff-Leg Deadlift, Suitcase Carry, Sumo Squat, T-bar Row, Trap Bar Carry, Turkish Get-up, Two-Arm Dumbbell Row, Underhand Barbell Row, Walking Lunge, Wide-Stance Leg Press, Z Press. *Squats and deadlifts (02052) [1]. The elliptical is its own entry (02048) [2]. Presses, rows, lunges and carries by likeness.*
- **MET 5.3** (5.7 kcal/min): Incline Treadmill Walk. *Climbing hills at 1 to 5 % grade (17034) [1].*
- **MET 5.8** (6.4 kcal/min): Shadow Boxing. *The app's own judgement.*
- **MET 6.0** (6.7 kcal/min): Back Squat, Barbell Hack Squat, Barbell High Pull, Barbell Lunge, Barbell Reverse Lunge, Barbell Snatch, Barbell Thruster, Bench Press, Box Squat, Clean and Jerk, Clean and Press, Deadlift, Decline Bench Press, Deficit Deadlift, Double Kettlebell Clean, Dumbbell Clean, Dumbbell Clean and Press, Dumbbell Push Press, Dumbbell Snatch, Dumbbell Thruster, Front Squat, Hang Clean, Hang Snatch, Incline Bench Press, Jefferson Deadlift, Kettlebell Clean, Kettlebell Clean and Press, Kettlebell Dead Clean, Kettlebell Jerk, Kettlebell Push Press, Kettlebell Sumo High Pull, Kettlebell Thruster, Landmine Clean and Press, Log Press, Medicine Ball Squat and Press, Overhead Squat, Pause Squat, Power Clean, Push Jerk, Push Press, Rack Pull, Snatch-Grip Deadlift, Split Jerk, Sumo Deadlift, Trap Bar Deadlift, Wide-Grip Bench Press, Zercher Squat. *Vigorous free weights, powerlifting or bodybuilding (02050) [1].*
- **MET 6.8** (7.7 kcal/min): Stationary Bike. *Stationary bike at 101 to 125 watts (01224) [1].*
- **MET 7.5** (8.7 kcal/min): Agility Ladder, Archer Push-up, Atlas Stone Load, Backward Overhead Medicine Ball Throw, Backward Sled Drag, Battle Ropes, Bear Crawl, Box Jump, Broad Jump, Burpee, Butt Kicks, Chest Dip, Chin-up, Clap Push-up, Commando Pull-up, Depth Jump, Devil's Press, Dragon Flag, Dumbbell Swing, Exercise Ball Pike, Exercise Ball Push-up, Frog Jump, Handstand Push-up, Hanging Windshield Wipers, High Knees, Hindu Push-up, Jump Squat, Jumping Jacks, Jumping Lunge, Kettlebell Pistol Squat, L-Sit Pull-up, Lateral Hops, Man Maker, Medicine Ball Chest Pass, Medicine Ball Push-up, Medicine Ball Slam, Mountain Climbers, Muscle-up, Neutral-Grip Pull-up, One-Arm Push-up, Pistol Squat, Plank Jacks, Plate Ground to Overhead, Pseudo Planche Push-up, Pull-up, Ring Dip, Ring Push-up, Rope Climb, Rotational Medicine Ball Throw, Rowing Machine, Running in Place, Sandbag Shouldering, Shrimp Squat, Side Medicine Ball Slam, Skater Jumps, Ski Erg, Sled Push, Sledgehammer Swing, Spiderman Push-up, Squat Thrust, Star Jump, Suspension Fallout, Suspension Pike, Suspension Push-up, T Push-up, Tire Flip, Toes to Bar, Towel Pull-up, Triceps Dip, Tuck Jump, Wall Ball, Wall Walk, Wide-Grip Pull-up, Yoke Walk. *Vigorous calisthenics (02020) and the rowing machine at 100 to 149 watts (02072) [1]. Jumps, sled, tire and rope climb by likeness. So is the ski erg: the Compendium has 10.5 for a slow to moderate double poling entry (02082).*
- **MET 8.0** (9.3 kcal/min): Air Bike. *Stationary bike at 126 to 150 watts (01228) [1].*
- **MET 9.3** (11.1 kcal/min): Shuttle Run, Stair Climber, Treadmill Run. *Stair treadmill (02065) and running at 9.7 km/h (12050) [1]. The others by likeness.*
- **MET 9.8** (11.7 kcal/min): Alternating Kettlebell Swing, Curved Treadmill Run, Double Kettlebell Swing, Kettlebell Clean and Jerk, Kettlebell High Pull, Kettlebell Snatch, Kettlebell Swing, One-Arm Kettlebell Swing, Overhead Kettlebell Swing. *Kettlebell swings (02058) [1]. The others by likeness.*
- **MET 11.8** (14.4 kcal/min): Double Unders, Jump Rope. *Rope jumping, 100 to 120 skips a minute (15551) [1]. The others by likeness.*

Which exercise belongs to which Compendium entry is the app's own judgement, as the
Compendium has few single exercises.

**Your own exercises** get 7.5 when the muscle group is cardio, 3.8 for bodyweight
repetitions, 2.8 for timed core exercises and 3.5 for everything else. An exercise
created with AI takes the MET the AI gives from the Compendium, if it is between 1.5 and 16.
One found in the free exercise databases can also get 2.3 (stretching), 5.0 (compound lifts for legs, back or
the whole body), 6.0 (powerlifting, Olympic lifting, strongman), 7.5 (plyometrics) or 9.8
(compound kettlebell exercises). An exercise you added keeps the MET it was given then.

## Trainer rides

**With power** (from the trainer or a power meter). The work you put into the pedals is
measured once a second:

```
work in kJ  = sum of watts, second by second / 1000
active kcal = work in kJ - resting kcal for the riding time
```

Why 1 kJ of work counts as 1 kcal: about 24 % of the energy you burn reaches the
pedals (gross efficiency), and 1 kcal is 4.184 kJ, so 1 / 0.24 / 4.184 = 0.996. The 24 %
is a common round figure and on the high side: studies measured 18.4 to 21.4 % at 150
watts [9] and 21.1 % in elite triathletes [10]. At 20 % you would burn about 20 % more in total than
the app shows.

**Example.** One hour at 150 watts is 540 kJ. Minus 73 kcal of resting burn:
**467 kcal**.

**Without power**, heart rate from a strap or a band is used if it covered at least 1 minute.
On a ride with power, a band only adds its heart rate; the calories stay. Uncovered time
adds nothing here. Without a body profile, resting burn is not taken off a ride with power, so the figure
is a little high. Pauses don't count. The calories in an exported TCX file are the
total, not the active ones.

## Outdoor rides

1. **Power meter**, if it covered at least half the moving time: the same as on the
   trainer. Gaps are filled at the average power.
2. **Heart rate**, if it covered at least half the moving time. Gaps are filled at the
   ride's average burn. If your band adds its heart rate later, the calories are worked
   out again, unless the ride has power.
3. **Speed and climbing** otherwise, from the average speed of every 30 seconds:

| Speed | MET |
| --- | --- |
| Below 3 km/h | 1.0 |
| 3 to 16 km/h | 4.0 |
| 16.1 to 19.2 km/h | 6.8 |
| 19.3 to 22.4 km/h | 8.0 |
| 22.5 to 25.6 km/h | 10.0 |
| 25.7 to 30.5 km/h | 12.0 |
| 30.6 km/h and faster | 16.8 |

```
active kcal = sum of (MET - 1) x kg x hours + climbing
climbing    = (kg + 10) x 9.81 x metres climbed / 0.24 / 4184
```

The METs are the Compendium's road cycling values [1]. Climbing is
the physical work of lifting you and a 10 kg bike at 24 % efficiency. Adding it to the
speed METs is the app's own choice.

The distance comes from a wheel sensor if there is one, then from the band's GPS if it recorded
the ride too, then from the phone's. The rules are the same as for [runs](#runs-and-treadmill).

**Example.** One hour at 20 km/h with 300 m of climbing at 80 kg: 560 + 264 =
**824 kcal**. Speed says little about effort in wind, in a group or downhill, so
a strap or a power meter makes a big difference here.

## Runs and treadmill

1. **Heart rate**, if it covered at least half the moving time. Gaps are filled at the
   run's average burn.
2. **Speed and climbing** otherwise, with the equations of the American College of
   Sports Medicine (ACSM) [11], with the resting part left out:

```
from 8 km/h (134 m/min): oxygen = 0.2 x metres per minute
slower (walking):        oxygen = 0.1 x metres per minute
climbing:                oxygen = 0.9 x metres climbed
active kcal = oxygen (ml per kg) x kg / 1000 x 5
```

Walks recorded on the Run tab use the same rules.

**Whose distance.** If the band recorded the run with its own GPS, its route goes before the
phone's: the app assumes that a band on the wrist has a freer view of the sky than a phone in a pocket.
The phone's stays when the band's

- leaves out over 5 % more of the time than the phone's,
- jumps at more than 2 % of its points, or
- gives a distance more than 15 % off a phone route without gaps.

Short stretches the band missed are filled with the phone's distance. Climbing always comes
from the phone. These limits are the app's own choice.

Oxygen turns into energy at 5 kcal per litre. Put simply, running costs
**1 kcal per kg per km** at any speed, walking half that, and every 100 m of climbing adds 0.45 kcal
per kg.

**Example.** 10 km in one hour with 100 m of climbing at 80 kg: 800 + 36 =
**836 kcal**.

The equations fit best above 8 km/h and between 3 and 6 km/h. Slow jogging in between
counts as walking, so it reads low. ACSM uses 1.8 for climbing while
walking; the app uses 0.9 for both, so steep walks read low too. The incline of a treadmill is not
known and not counted. If you correct the distance of a treadmill run when you finish,
the calories follow. Climbing comes from GPS height, smoothed and counted in steps of at
least 3 m.

## Activities logged by hand

If you type the calories, they are used as they are. Otherwise:

```
active kcal = (MET x effort - 1) x kg x hours
effort: light 0.75, moderate 1.0, hard 1.25
```

The three effort factors are the app's own choice.

If your band measured your heart rate for at least half of the activity, the
[heart rate calculation](#calories-from-heart-rate) replaces this estimate. Calories or a heart rate
you typed stay.

| Activity | MET | Compared with the 2024 Compendium [1] |
| --- | --- | --- |
| Soccer | 7.0 | Same: casual, 7.0 (a competitive game is 9.5) |
| Futsal | 7.8 | Same |
| Basketball | 7.5 | Same: general. A game is 8.0 |
| Tennis | 6.8 | Same: general. Singles 8.0, doubles 4.5 to 6.0 |
| Padel | 6.0 | Not listed. The app's own estimate |
| Volleyball | 4.0 | Same. Competitive 6.0 |
| Badminton | 5.5 | Same: social games. Competitive 7.0 |
| Swimming | 6.0 | Same: leisurely. Laps 5.8 to 9.8 |
| Hiking | 6.0 | Same |
| Walking | 3.8 | Same: at 4.5 to 5.5 km/h |
| Cycling | 7.0 | Same: general |
| Dancing | 5.0 | Same as moderate folk dancing. Other kinds 3.8 to 9.8 |
| Yoga | 2.3 | Same |
| Martial arts | 7.5 | Between 5.3 (beginners) and 10.3 (moderate pace) |
| Climbing | 7.0 | Between 5.8 (easy to moderate) and 7.3 (difficult) |
| Other | 5.0 | The app's own middle value |

**Example.** One hour of soccer at 80 kg: light **340 kcal**, moderate **480 kcal**,
hard **620 kcal**.

## Sports from plugins

An installed sport brings its own formula. It can use minutes, effort, weight, distance,
your answers and the app's own [heart rate calories](#calories-from-heart-rate). The app
keeps the result between 0 and 24 kcal per kg per hour, which is 25 MET, more than
any sport in the Compendium. When a session is tracked live, sensors must cover at least half the time for the
whole-session heart rate figure to be used.

If your band covered at least 80 % of a session tracked with the phone, the plugin's formula runs again once
the band has synced, with its heart rate where no strap measured. For a session logged by hand, half is enough.

The tennis example uses heart rate when there is one, otherwise MET 8.0 for singles,
4.5 for doubles and 5.0 for practice, without the breaks. The formula of each plugin is
in its file; see [Plugin API](plugin-api.md#sport-plugins).

### Soccer

The [soccer example](../plugins/examples/soccer.fittrack) works out the energy of every second,
because standing, walking and sprinting take very different amounts. It uses the first of these it has:

1. **Heart rate**, with the app's [own formula](#calories-from-heart-rate). It also covers the effort that
   movement does not show, such as duels, jumps and the minutes of recovery after a sprint.
2. **Movement**, from GPS speed and how fast it changes. This is the *metabolic power* model of
   di Prampero and Osgnach [15], with the running cost of Minetti and Pavei [16]: speeding up on
   the flat costs as much as running up a slope.
3. **Time**, when neither is measured: `(MET x effort - 1) x kg x hours`, with MET 9.5 for a competitive
   match, 7.0 for a friendly or training, 7.8 for futsal and 3.5 for walking football [1].

In the plugin's settings, movement can go first.

```
slope    = (acceleration + 0.0037 x speed²) / 9.81
W per kg = speed x cost(slope) x √(slope² + 1)
running  = 4.66 x e^(-4 x slope) + 39.5 x slope      speeding up or steady
           4.66 x e^(13 x slope) - 8.34 x slope      slowing down
```

Slow movement uses the model's own formulas for walking. The formulas are checked against
**floodlight**, an open source library for match data [17]. It takes 3.6 J per kg and
meter for steady running; the plugin takes 4.66, for running on grass [18].

| Phase, at 80 kg | W per kg | Active kcal per minute |
| --- | --- | --- |
| Walking, 5 km/h | 3.2 | 3.6 |
| Jogging, 10 km/h | 13.1 | 15.0 |
| Running, 17 km/h | 22.9 | 26.2 |
| High speed, 22 km/h | 30.3 | 34.8 |
| Sprinting, 27 km/h | 38.4 | 44.1 |
| At 10 km/h, speeding up by 2 m/s² | 29.0 | 33.2 |

- **Movement alone reads low.** In one study it missed 29 % of the energy measured during drills
  with the ball, and 85 % in the breaks between them [19]. That is why heart rate goes first.
- Standing counts at least 0.3 kcal per kg per hour. On sand, running costs 1.6 times and walking 2.1
  times as much, the [figures usually given](https://www.livescience.com/why-is-it-so-hard-to-walk-on-sand)
  (walking 2.1 to 2.7). The first number and the choice of the lower one are the plugin's own.
- **Indoors** there is no GPS, so speed comes from steps: 0.7 m each up to 140 a minute, and the length in the
  settings (1 m at first) above that. Both lengths are the plugin's own choice.
- **With a band and without the phone**, the live figures come from heart rate and the band's steps, with the same step
  lengths. Once the band has synced, every second is worked out again with these formulas from what the band recorded. The
  speed is then taken from the places of its GPS route, each evened out with the second before and after.

## Workouts from a band or watch

Workouts read from Health Connect, or from a Huawei band connected directly, keep the
**active calories the band or its app reported**. KinAttic does not know that formula and doesn't change the figure. If
there are none but there is an average heart rate, the
[heart rate calculation](#calories-from-heart-rate) is used for the whole duration.
Example: 45 minutes at an average of 140 bpm gives **550 kcal**. With neither, the
workout counts as time but adds no calories.

If the band recorded a workout you also tracked in KinAttic and they overlap by at
least half of the shorter one, only KinAttic's own counts for the time they share. If the band's
went on for at least 10 minutes outside your KinAttic workouts, the rest is added as its own
entry: the band's calories less those already counted. Example: the band logs a 63 minute walk with **200 kcal**, and you tracked a 10 minute run
in it with 82 kcal. The day counts 82 + 118 = 200 kcal. A band workout you attached by hand adds
nothing of its own. The rest never gets less than half of what its share of the time would
give, because you were still moving then. That limit is the app's own choice.

What the band measured during the shared time is not lost: its heart rate and route go into your KinAttic
workout, as described under [heart rate](#calories-from-heart-rate) and [runs](#runs-and-treadmill).

## The whole day

```
burn    = resting burn x daily life + active kcal of all workouts + device plugins
balance = food eaten - burn
```

- **Daily life** is what you pick in the body profile, for everything outside
  workouts: 1.2 (desk job), 1.375 (on your feet some of the day) or 1.55 (active job).
  These are the app's own choice of common values. The physical activity levels of the FAO and WHO
  are higher (1.40 to 1.69 for a sedentary life [12]) because they include exercise, which
  the app adds on its own.
- **Steps are not turned into calories.** They are part of daily life.
- **Device plugins** can add or take off energy for a reading. The thermometer
  example adds 10 % of resting burn per degree of fever, a round figure of the plugin's own. The app
  limits every plugin to half your resting burn.
- **Weight projection** takes 7,700 kcal per kg of body weight. This common rule is
  an oversimplification: the real figure depends on body fat and on how much you lose
  [13]. The projection also lets the pace fade, by 24 kcal a day for every kg the body has changed
  [20], since a lighter body burns less. How far a weigh-in (0.5 kg) and a food log (250 kcal a
  day) may be off is the app's own estimate.

Example: 1,755 x 1.2 = 2,106 kcal, plus the 45-minute gym workout (216) = 2,322 kcal.

**Saved workouts.** A new weigh-in does not change the calories of workouts you already did: each
one uses the weight, age and resting heart rate of its own day. Workouts from before that weigh-in keep
the figure they have.

**When a band adds data**, the workout is worked out again. KinAttic looks at the workouts of the last
3 days after each sync, and once at every older one. The figure the
workout had before is kept, too.

In December 2026 the effort values moved to the 2024 Compendium. The first time you open that version, or restore an
older backup into it, the app works out every saved workout again, once, with the formulas on this page:

- **Gym workouts, trainer rides, outdoor rides, runs and activities logged by hand** get new
  calories where the result differs. Everything else about them stays.
- **Not changed:** calories you typed yourself, calories your band reported, sessions tracked live
  with a sport plugin, and workouts that lack the data. Typed calories are not marked as typed, so an
  activity logged by hand is only updated when its figure is exactly what the app had suggested.
- **The earlier figures are kept** in the app's data and in backups.

## Known limits

- **1 MET is not the same for everyone.** One study found that 1 kcal per kg per
  hour is about 20 % more than people really burn at rest [14]. METs are also averages for adults
  of 19 to 59 [1].
- **Two resting values.** MET estimates take off 1 kcal per kg per hour; heart rate
  and power take off your Mifflin-St Jeor resting burn. The difference is small: 80 against
  73 kcal an hour for the example person.
- **A small overlap.** Your daily life factor also runs during a workout. For the
  example person that is 15 kcal per hour of exercise.
- **After the workout.** The extra burn while you recover is not added.

## Studies and sources

1. Herrmann SD and others. 2024 Adult Compendium of Physical Activities: a third update of the energy costs of human activities. *J Sport Health Sci* 2024;13(1):6-12. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC10818145/), [values](https://pacompendium.com/). Codes such as 02054 are its entry numbers.
2. 2011 Compendium of Physical Activities. [Values](https://fitmum.ku.dk/2011_Compendium_of_Physical_Activities.pdf).
3. Mifflin MD and others. A new predictive equation for resting energy expenditure in healthy individuals. *Am J Clin Nutr* 1990;51(2):241-7. [Abstract](https://scilit.com/publications/baea50d2626845fffaf0b891044acad3).
4. Keytel LR and others. Prediction of energy expenditure from heart rate monitoring during submaximal exercise. *J Sports Sci* 2005;23(3):289-97. [Abstract](https://pubmed.ncbi.nlm.nih.gov/15966347/).
5. Tanaka H, Monahan KD, Seals DR. Age-predicted maximal heart rate revisited. *J Am Coll Cardiol* 2001;37:153-6. [Abstract](https://pubmed.ncbi.nlm.nih.gov/11153730/).
6. Haltom RW and others. Circuit weight training and its effects on excess postexercise oxygen consumption. *Med Sci Sports Exerc* 1999;31(11):1613. [Abstract](https://journals.lww.com/acsm-msse/Fulltext/1999/11000/Circuit_weight_training_and_its_effects_on_excess.18.aspx).
7. Farinatti PT, Castinheiras Neto AG. The effect of between-set rest intervals on the oxygen uptake during and after resistance exercise sessions performed with large- and small-muscle mass. *J Strength Cond Res* 2011;25(11):3181-90. [Abstract](https://pubmed.ncbi.nlm.nih.gov/21993043/).
8. Reis VM and others. Are wearable heart rate measurements accurate to estimate aerobic energy cost during low-intensity resistance exercise? *PLoS ONE* 2019;14(8):e0221284. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC6705857/).
9. Matomäki P, Linnamo V, Kyröläinen H. A comparison of methodological approaches to measuring cycling mechanical efficiency. *Sports Med Open* 2019;5:23. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC6557926).
10. Carlsson M and others. Gross and delta efficiencies during uphill running and cycling among elite triathletes. *Eur J Appl Physiol* 2020;120(5):961-8. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC7181553/).
11. American College of Sports Medicine metabolic equations for walking and running. [Table](https://www.depts.ttu.edu/ksm/_documents/grad/acsm_comps/6a_Formulas_for_Met_Calucations-Table_7.3.pdf).
12. FAO, WHO and UNU. Human energy requirements, 2001. [Chapter 5](https://www.fao.org/4/y5686e/y5686e07.htm).
13. Hall KD. What is the required energy deficit per unit weight loss? *Int J Obes* 2008;32(3):573-6. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC2376744).
14. Byrne NM and others. Metabolic equivalent: one size does not fit all. *J Appl Physiol* 2005;99(3):1112-9. [Abstract](https://pubmed.ncbi.nlm.nih.gov/15831804/).
15. di Prampero PE, Osgnach C. Metabolic power in team sports, part 1: an update. *Int J Sports Med* 2018;39(8):581-7. [Abstract](https://www.thieme-connect.de/products/ejournals/abstract/10.1055/a-0592-7660).
16. Minetti AE, Pavei G. Update and extension of the 'equivalent slope' of speed changing level locomotion in humans. *J Exp Biol* 2018;221:jeb182303. [Article](https://journals.biologists.com/jeb/article/221/15/jeb182303/19414/Update-and-extension-of-the-equivalent-slope-of).
17. floodlight, open source Python library (`MetabolicPowerModel`, 1.2.0, MIT). [PyPI](https://pypi.org/project/floodlight/).
18. Savoia C and others. The validity of an updated metabolic power algorithm based upon di Prampero's theoretical model in elite soccer players. *Int J Environ Res Public Health* 2020;17(24):9554. [Article](https://mdpi.com/1660-4601/17/24/9554).
19. Buchheit M and others. Monitoring locomotor load in soccer: is metabolic power, powerful? [Abstract](https://www.iat.uni-leipzig.de/datenbanken/iks/ta/Record/4037848).
20. Hall KD and others. Quantification of the effect of energy imbalance on bodyweight. *Lancet* 2011;378(9793):826-37. [Article](https://pmc.ncbi.nlm.nih.gov/articles/PMC3880593/).
