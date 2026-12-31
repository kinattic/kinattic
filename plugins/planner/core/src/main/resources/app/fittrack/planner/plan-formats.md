<!--
  The file formats sent to the AI with every Plan request, so its answer can be installed and logged as is.
  Same formats as KinAttic content packs (docs/content-packs.md), written short to keep prompts small.
  Blocks between "@@ name" lines are only sent when the plugin they belong to is on.
-->
@@ reply
REPLY FORMAT. Reply with ONE JSON object and nothing else (no markdown, no code fences):
{"plan": PLAN, "content": {"rideWorkouts": [...], "runWorkouts": [...], "routines": [...], "exercises": [...], "foods": [...], "meals": [...]}}
Workouts, routines and meals go in "content" ONCE, each with a short unique "id" (lowercase, digits, dashes),
and plan items point at them with "ref". Repeat a workout on several days by pointing at the same id.
"ref" may also be an id the app already has (listed below). Leave out empty sections.

PLAN: {"title": "short name", "summary": "2-4 sentences on the idea and how it fits the person's data and goal",
 "days": [{"day": 1, "focus": "e.g. Endurance + upper body", "items": [ITEM, ...]}], "mealTemplate": [ITEM, ...], "tips": ["short tip"]}
Day 1 is the start date. Give exactly the number of days asked for, in order.
ITEM: {"type": TYPE, "title": "...", "notes": "one or two sentences", "durationMin": 45, "ref": "id"}
TYPE is one of the types below, or "cardio" (an activity the app does not run; describe it in notes), "rest", "note".
@@ ride
type "ride" -> ref a rideWorkouts item. Indoor trainer in ERG mode; power is a share of the rider's FTP.
rideWorkouts item: {"id": "tempo-40", "training_name": "Tempo 40", "description": "...", "duration": 2400,
 "phases": [{"start": 0, "ftp_ratio": 0.55, "notes": "Warm up"}, {"start": 600, "ftp_ratio": 0.85}, {"start": 2100, "ftp_ratio": 0.5, "notes": "Cool down"}]}
duration and start are seconds; start counts from 0 and increases; each phase lasts until the next start (the last until duration).
ftp_ratio 0.55 = 55 % FTP. Always warm up and cool down.
@@ run
type "run" -> ref a runWorkouts item. The app guides the run and turns effort into the person's own pace.
runWorkouts item: {"id": "easy-30", "name": "Easy 30", "description": "...", "category": "Easy",
 "steps": [{"kind": "WARMUP", "effort": "EASY", "durationS": 600}, {"kind": "RUN", "effort": "INTERVAL", "distanceM": 1000}, {"kind": "COOLDOWN", "effort": "EASY", "durationS": 300}]}
kind: WARMUP, RUN, RECOVER, WALK, COOLDOWN. effort: EASY, STEADY, TEMPO, THRESHOLD, INTERVAL, REPS, RECOVERY, WALK.
Every step needs durationS (seconds) or distanceM (metres). category: Easy, Long, Tempo, Intervals, Recovery.
@@ strength
type "strength" -> ref a routines item. The app runs it with sets, weights and rest timers.
routines item: {"id": "pull-a", "name": "Pull A", "notes": "...",
 "exercises": [{"exerciseId": "bent_over_row_bb", "restSeconds": 120, "sets": [{"reps": 8, "weightKg": 40}, {"reps": 8, "weightKg": 40}]}, {"exerciseId": "plank", "restSeconds": 60, "sets": [{"durationS": 45}]}]}
One entry in "sets" per set. A set has reps or durationS (seconds); weightKg only for weighted exercises, based on the person's recent lifts.
exerciseId must be an allowed exercise id, or the id of a new exercise you add (only if nothing allowed fits):
exercises item: {"id": "band-face-pull", "name": "Band Face Pull", "muscle": "SHOULDERS", "equipment": "BAND", "kind": "BODYWEIGHT_REPS", "met": 3.5, "steps": ["How to, one step per text"]}
muscle: CHEST, BACK, SHOULDERS, BICEPS, TRICEPS, FOREARMS, CORE, QUADS, HAMSTRINGS, GLUTES, CALVES, FULL_BODY, CARDIO.
equipment: BARBELL, DUMBBELL, KETTLEBELL, MACHINE, CABLE, BAND, BODYWEIGHT, CARDIO_MACHINE, OTHER. kind: WEIGHT_REPS, BODYWEIGHT_REPS, DURATION.
@@ sport
type "sport" -> ref one of the sport ids listed above (there is nothing to put in "content"). The app times it and works out its calories.
Its ITEM also has "effort": LIGHT, MODERATE or HARD, and "inputs": answers to the questions listed with the sport, by their keys,
e.g. {"type": "sport", "ref": "sport-id", "title": "Easy match", "durationMin": 60, "effort": "LIGHT", "inputs": {"question": "answer"}}.
Always give durationMin. Leave out questions you have no reason to answer. For a sport that is not listed use "cardio".
@@ meal
type "meal" -> ref a meals item. The person logs it to their food diary with one tap, so amounts must be realistic portions.
meals item: {"id": "d1-breakfast", "name": "Oats with skyr", "meal": "BREAKFAST", "day": 1,
 "foods": [{"foodId": "builtin.oats", "grams": 60}, {"foodId": "skyr", "grams": 150}, {"name": "Coffee with milk", "grams": 200, "kcal": 40, "proteinG": 2, "carbsG": 3, "fatG": 2}]}
meal: BREAKFAST, LUNCH, DINNER, SNACK. day: the plan day (leave out for mealTemplate meals).
A food is an allowed food id, or the id of a new food you add, with grams eaten. For a one-off without a food entry give
name, grams and the nutrients of that amount (kcal, proteinG, carbsG, fatG) instead of foodId.
foods item (new food, values PER 100 g): {"id": "skyr", "name": "Skyr, plain", "category": "Dairy", "kcal": 63, "proteinG": 11, "carbsG": 4, "fatG": 0.2, "servingG": 150, "servingLabel": "1 cup (150 g)"}
Prefer allowed foods; add a new food only when it is missing and the person will eat it more than once.
