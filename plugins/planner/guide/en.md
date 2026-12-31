<!-- chapters 50 -->
## AI assistant

<img src="images/plan.png" width="250" alt="Assistant">

The assistant reads your profile, weight trend, goals, last 4 weeks of workouts
and 2 weeks of food, and suggests today's workout or a plan for 3 days up to 4
weeks, built from what your plugins can do.

**Set up** (once):

1. Tap **Set up** (or the cog) to open **Assistant settings**.
2. Choose a provider: **Anthropic (Claude)**, **OpenAI**, **Google Gemini** or
   **OpenRouter**. Tap **Get a key ›**, create an API key on the provider's site
   and paste it.
3. Pick a model (or **Load my models**). The list shows what each one costs per million
   tokens in and out, as far as the app knows it, and free models come first. Then check the spending **limits**.
   Defaults: about $5 a month, 20 requests a day, 12k output tokens per request.
   The app checks the worst-case cost before every request.

<img src="images/settings-planner.png" width="250" alt="Assistant settings"> <img src="images/settings-planner-2.png" width="250" alt="Voice input">

**Use it**: type what you want (e.g. "Lose 3 kg by March with 3 rides and 2 gym
sessions a week, vegetarian meals"), pick a horizon (**Today**, **3 days**,
**1 week** …) and tap **Ask the assistant**. The answer is a plan for that time. Each plan card has actions: ride a planned workout now
or save it to the Ride list, start or save a gym routine, or log a planned meal. A plan can include sports from
[plugins you installed](#installing-a-plugin) too: **Start** opens the sport, **Log as done** enters it without tracking.
Today's workout also waits on [Home](#home-dashboard). Share and delete a plan with the icons at the top right of its card.
Plans that bring their own workouts and meals have **Add all to my lists**, which
puts them on the Ride, Run, Gym and Food tabs. Meals from plans and shared files
also appear on the Food tab under **Meals to log**, one tap per meal,
with the names of the foods in each. **Unknown food** is a food you have deleted since.

**Use another AI chat instead**: **Copy prompt** and **Share prompt** under **Ask the assistant** give you
the whole request as one text to paste into another chat, such as Gemini or ChatGPT. It works without a provider,
a key or the internet. The text holds what you typed, the instructions and the items switched on under
[What to send](#what-to-send), so whoever you give it to can read them. Attached files are only named in it, so attach
them in the other chat yourself. The app can't read the other chat's answer back in.

### Speak instead of typing

Tap the **microphone** in the request box and say what you want. Your words appear
after anything already typed, so you can correct them; nothing goes to the AI until
you send the request. Tap the microphone again when you are done, or just stop
talking. The same microphone is in every **AI quick import** box (Food, Gym and
Ride) and in the search for runs, where the free searches use your words too.

<img src="images/voice-input.png" width="250" alt="Dictating a request">

- The phone itself turns your voice into text: no AI key, no cost, and no recording
  leaves the phone. This needs Android 12 or later and a phone that offers offline
  speech recognition to apps. If yours doesn't, the app says so, and the microphone
  on your keyboard still works in these boxes.
- Speak the language the app is set to. If Android doesn't have that language for
  speech yet, the app offers to **Download** it once.
- The first time, Android asks whether KinAttic may use the microphone. It only
  listens while the microphone is lit, for up to 2 minutes, and stops when you leave
  the screen.

**With your AI provider instead**: **Assistant settings › Voice input › Use your AI
provider for voice input** sends the recording to the provider you selected, which
writes it out. Try it if the phone misunderstands you often, or can't do your language. It is
off until you switch it on, and works with **OpenAI**, **Google Gemini** and **OpenRouter**.
Anthropic (Claude) doesn't take recordings, so with it your voice stays on the phone. A
recording usually costs under a cent and counts as one request in your limits. The app
deletes the recording as soon as it is sent. On Gemini's free tier, Google may use
what you send to improve its products.

### Attach photos and files

Tap **Attach photo or file** under the request box. The app asks what you want to
attach:

- **Take a photo**: opens the camera app.
- **Choose photos**: pictures and screenshots on the phone.
- **Choose a file**: PDF, text, CSV, GPX, JSON and similar. For Word or Excel,
  save the file as PDF or CSV first.

<img src="images/attach-menu.png" width="250" alt="What do you want to attach?">

For example, attach your coach's training plan as a PDF, a photo of the equipment
at your hotel gym or a screenshot of a race result, and say what to do with it.
The request text can stay empty. The same button is on every **AI quick import**
box (Food, Gym and Ride): photograph a nutrition label, a plate, a gym machine or
a workout written on a whiteboard, then tap **✦ Ask AI** (**Search and fill** on a
new routine).

- Up to 5 files per request. PDFs can have up to 50 pages and 10 MB.
- Tap the **×** next to a file to take it out before sending.
- Files add to the cost of a request, PDFs most of all. The cost shown under the
  button on the Assistant tab includes them, and your spending limits apply.
- Photos are scaled down and sent without the location the camera saved in them.
  PDFs and text files are sent as they are.
- The app doesn't keep the files. After a plan arrives they leave the request box;
  if the request fails they stay, so you can try again.
- The model has to be able to read pictures or PDFs. If yours can't, the
  provider's error is shown and you can pick another model.

### What to send

Under the request box, the **What to send** card lists everything the plugins
that are on can tell the AI (your profile and weight, body composition, runs,
gym workouts and best sets, rides, sleep and vitals, activities logged by hand,
plugins you installed …), with the size of each. Tap it to open the list:

- Switch an item off to leave it out. Plugins you installed start switched off.
- Hold an item and drag it to change the order; the AI reads them top to bottom,
  so put what matters most first.
- Tap an item to see exactly the text that would be sent. Items with nothing
  recorded yet are greyed out.

Your choice and order are kept for the next request. Fewer items make requests
cheaper and help when a provider limits request size.

**Recent prompts**: the last 20 requests you sent, including ones that failed or
were cancelled, with why they failed. The card is collapsed; tap it to open the
list, tap a prompt to put it back in the request box, or **Open** the plan it made.
Attached files are listed by name only; attach them again to resend them.

API keys are stored encrypted on the phone and are not included in backups.
The same provider powers the AI quick import boxes on Food, Gym and Ride.
