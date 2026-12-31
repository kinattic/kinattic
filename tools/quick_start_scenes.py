"""Scenes of the quick start video and their words.

LAYOUT says what each scene shows: shots (screenshot names from DocsScreenshots), the accent
colour, when the second one takes over (cut, the first words of the sentence it comes with; the one nearest the middle by default), and which bottom tab to pulse (index in the default tab order: Home, Gym, Ride, Run,
Food, Weigh in, History, Assistant). TEXT has, in the same order, the scene's tag, title, on-screen text and
narration ("say"; captions follow it sentence by sentence). On-screen and spoken names of buttons
and screens must match the app's own strings. The video is published in English only.
"""

LAYOUT = [
    dict(kind='intro'),
    dict(kind='text', acc='src'),
    dict(shots=['open-shared-file', 'shared-routine'], acc='train', cut='Your friend taps'),
    dict(kind='text', acc='src'),
    dict(shots=['plugins', 'plugins-packs'], acc='src', cut='Content packs'),
    dict(shots=['home', 'home-week'], acc='home', tab=0, cut='Then come'),
    dict(shots=['train', 'train-exercises'], acc='train', tab=1, cut='Search more'),
    dict(shots=['ride', 'ride-workouts'], acc='ride', tab=2, cut='On a smart trainer'),
    dict(shots=['run', 'run-plans'], acc='run', tab=3, cut='Follow'),
    dict(shots=['food', 'food-goals'], acc='food', tab=4, cut='Under Goals'),
    dict(shots=['home-weight', 'weigh-in-clothes'], acc='home', tab=5, cut='A smart scale'),
    dict(shots=['devices', 'workout-measured'], acc='src', cut='Wearing'),
    dict(shots=['huawei-band-pair', 'phone-steps'], acc='src', cut='Forgot'),
    dict(shots=['plan', 'voice-input'], acc='plan', tab=7, cut='Type what'),
    dict(shots=['history', 'history-more'], acc='hist', tab=6, cut='Slide a finger'),
    dict(shots=['workout-charts', 'workout-charts-moment'], acc='ride', cut='Slide a finger'),
    dict(kind='text', acc='run'),
    dict(shots=['plugin-tennis', 'plugin-live'], acc='run', cut='Your heart rate'),
    dict(shots=['home-cards', 'plugin-home'], acc='home', cut='Drag it'),
    dict(shots=['sources-backup'], acc='src'),
    dict(kind='outro'),
]

TEXT = {
    'en': [
        dict(title='KinAttic', lines=['All your fitness data, from every device, in one app.', 'Kept by you. Shared with your kin.'], say="Welcome to KinAttic. The name has two parts. Kin are the people you train with and share with. The attic is your own place at home, where everything you record is kept. Here's what that means, and how the app works."),
        dict(step='Privacy', title='Your data stays with you', lines=['Everything is stored on your phone. No account, and no server to send it to.', 'What you share goes straight from you to a friend, never through us.', 'Free, with no ads and no tracking of any kind.', 'It goes online only when you ask: a search, street maps or your own AI.'], say="First, the most important part: your data stays with you. Everything you record is stored on your phone. There's no account, and no server to send it to, so nothing about you is kept anywhere else. When you share a workout, it goes straight from you to a friend, never through us. The app is free, with no ads and no tracking of any kind. It only goes online when you ask it to. A search sends just the words you typed, street maps ask for the area on screen, and an AI plan goes to your own provider, with only what you choose to send."),
        dict(step='Community', title='Shared within the community', body='Workouts, routines, plans, exercises, foods and plugins travel as small .fittrack files. Send one over any chat; your friend taps it and chooses Add.', say="KinAttic grows with its community. Every workout, routine, run, plan, exercise and food has a share button. It sends a small file over WhatsApp, mail or any chat. Your friend taps the file, sees what's inside, and taps Add. It lands right in their lists. New sports and devices are shared the same way, as plugin files."),
        dict(step='Basics', title='A small core with plugins around it', lines=['The core keeps your records, draws Home and History, and connects the plugins.', 'Everything else is a plugin: each sport, food, the scale, sensors, watches, the assistant.', 'A plugin says which data it can use, and gives back calories and results.', "The app checks every plugin file first. Plugins can't reach your data or the internet."], say="Now the basics. KinAttic is a small core with plugins around it. The core keeps your records, draws Home and History, and connects the plugins with each other. Everything else is a plugin: each sport, food, the scale, your sensors, your watch, and the assistant. A plugin tells the app which data it can use, like heart rate, and gives back calories and results. The app checks every plugin file before installing it, and a plugin can't reach your other data or the internet."),
        dict(step='Plugins', title='Turn plugins on or off', body='Settings › Plugins: every sport and device has a switch. Content packs bring workouts, exercises and foods; language packs bring the app in more languages.', say="Under Settings, Plugins, every sport and device has a switch. Turn off what you don't use, and its tab and cards go away. Nothing you recorded is lost. Content packs bring workouts, exercises and foods, and language packs bring the app in Spanish, German and more."),
        dict(step='Home', title='Everything in one place', body='Your next workout, calories left, steps and sleep, and every workout of the week, from every plugin. Hold a card and drag it to change the order.', say="Home brings every plugin together. The first card is your next workout, from your plan or your favorites. Then come the calories you have left, steps and sleep from your watch or band, and every workout of the week. Hold any card and drag it, to put Home in your own order."),
        dict(step='Built-in plugin', title='Gym', body='Build routines or start an empty workout. More than 500 exercises, by name, muscle or equipment. The rest timer runs with the screen off.', say="Now the plugins that come with the app. Gym is for strength training. Build your own routines, or start an empty workout. Search more than five hundred exercises by name, muscle or equipment. The rest timer keeps going with the screen off."),
        dict(step='Built-in plugin', title='Ride', body='Smart trainers in ERG mode with structured workouts, or GPS rides outdoors with any power meter, cadence sensor or strap.', say="Ride covers indoors and out. On a smart trainer, ride freely in ERG mode, or pick a structured workout scaled to your FTP, or build your own. Outdoors, the phone's GPS records your route, with any power meter, cadence sensor or heart rate strap you paired."),
        dict(step='Built-in plugin', title='Run', body='Outdoor runs and walks with GPS, treadmill runs, training plans for 5K and 10K, and a voice coach.', say="Run tracks outdoor runs and walks with GPS, and treadmill runs, with a voice coach that reads out your splits. Follow a training plan for a 5K or a 10K, or make your own runs and plans."),
        dict(step='Built-in plugin', title='Food', body='Search the catalog, look a product up on the web for free, or quick add the calories. Goals and body sets your daily calorie goal.', say="Food is your food log. Search the catalog, look a product up on the web for free, or just add the calories. Under Goals and body, fill in your profile, and the app suggests a daily calorie goal that meets your weight goal in time."),
        dict(step='Built-in plugin', title='Weigh in', body='Type your weight, or step on a smart scale for body fat, muscle and more. Home shows when you are likely to reach your goal.', say="Weigh in keeps your weight. Type it in, and Home shows when you're likely to reach your goal. A smart scale adds body fat, muscle and more, and the app can take off the weight of your clothes."),
        dict(step='Built-in plugin', title='Sensors', body='Heart rate straps, power meters, cadence sensors and smart trainers: pair as many as you like. Strap, band and phone make one result.', say="Your sensors are plugins too. Pair a heart rate strap, power meter, cadence sensor or smart trainer, as many as you like. Wearing a strap and a band, with the phone in your pocket? KinAttic makes one result out of them, and nothing is counted twice."),
        dict(step='Built-in plugin', title='Band, watch and phone', body='Health Connect brings in steps, sleep and workouts, and is only read. Garmin, Huawei and Amazfit have plugin files. The phone counts steps when you forget the watch.', say="Bands and watches come in through Health Connect, which KinAttic only reads. Garmin watches, the Huawei Band 4 Pro and Amazfit watches can also connect directly with a plugin file, for live heart rate in every workout. Forgot your watch? The phone counts your steps and finds your walks."),
        dict(step='Built-in plugin', title='Assistant', body='Workouts, meals and plans from your own Claude, OpenAI, Gemini or OpenRouter account. Type it, or say it.', say="The Assistant plans workouts, meals and whole training plans from your data, using your own AI account. Type what you want, or tap the microphone and say it. You choose exactly what it may send."),
        dict(step='History', title="See how far you've come", body='Lifetime totals, weekly and monthly trends, and a summary of every week.', say="History shows your lifetime totals, with weekly and monthly trends, and a summary of every week. Slide a finger over any chart to read its values."),
        dict(step='Workouts', title='One page for every workout', body='Every finished workout, from any sport, opens the same page: route, charts of everything measured, zones and records.', say="Every finished workout, from any sport or plugin, opens the same page, with its route, the charts of everything that was measured, and your records. Slide a finger over the charts to read every value at that moment."),
        dict(step='Example plugin', title='Tennis, from one file', lines=['Open tennis.fittrack: the app checks it and shows what it brings.', 'Tap Install. Tennis gets its own start card, settings and guide.', 'It uses your strap or watch for heart rate.', 'It works out calories and hard minutes by itself.'], say="Now an example of a plugin you add yourself: tennis. It's a single file that anyone can write and share. Open it, and the app checks it and shows what it brings. Tap Install, and tennis gets its own start card, settings and guide."),
        dict(step='Example plugin', title='Play a match', body='Tap Start, choose singles or doubles, and play. Your strap or watch is used by itself.', say="Tap Start, choose singles or doubles, and play. Your heart rate strap or watch is used automatically, and tennis works out the calories and your hard minutes. The match counts in your week, your history and your AI plans, like any other workout."),
        dict(step='Example plugin', title='A card on Home', body='Settings › Look and language › Home cards: switch on the tennis card, and drag it into place.', say="Like every plugin, tennis can put a small card on Home. Switch it on under Look and language, Home cards. Drag it where you want it, here or right on Home."),
        dict(step='Backup', title='Back it up', body='Settings › Backup › Export backup saves everything, settings included, to one file. Restore checks the file first and shows what comes back.', say="Since your data lives only on your phone, back it up. Under Settings, Backup, tap Export backup to save everything to one file, and keep it wherever you like. On a new phone, tap Restore. The app checks the file first, and shows you what comes back."),
        dict(title="You're set", lines=['Need help? Tap the question mark on Home.', 'The user guide opens, and you can search it.'], foot='Screens show sample data.', say="That's KinAttic: your data, your devices, your community. If you need help, tap the question mark on Home. The full user guide opens, and you can search it."),
    ],
}

# How names the voice would misread are spoken (captions keep the written form).
SPOKEN = {
    'en': {'.fittrack': 'fit track', '4': 'four', '5K': 'five K', '10K': 'ten K'},
}
