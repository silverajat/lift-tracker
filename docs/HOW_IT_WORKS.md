# How Life works out its numbers

The app shows results, not methods. This file holds the explanations that used to be on screen.

- **Photo estimates at home (25 Dec):** on home days the photo estimate is told it's home-cooked Indian and Indonesian food with home portions: a homemade roti without ghee is about 30 g atta, 40-45 g cooked, ~100 kcal (it had judged one as a 95 g restaurant roti). Singapore days keep the hawker-stall instructions. Your fixes to its grams still teach it either way.

## Recovery (1–99%)

Each morning, compared with your last 30 days (needs 5+ days of data).

Only last night counts: HRV and breathing rate recorded up to an hour after you wake, and resting heart rate as the lowest 10-minute average while you slept. The Fitbit's own daily resting heart rate keeps being revised through the day, which used to move the score after you'd woken up (49 in the morning, 58 by the evening). Its daily figure is still used until 5 nights of the sleeping one are in. The lowest sleeping heart rate sits well under Google's resting heart rate (often 10 bpm or more: 41 against ~52 in December), since Google's also counts calm time awake; the score only compares it with your own usual sleeping figure. The score can still change in the morning while last night's data is syncing.

| Part | Weight | How it counts |
|---|---|---|
| HRV last night (ln RMSSD) | 35% | Near your normal or a little above is good. Far off in either direction counts against you: a big drop means stress, illness, alcohol or hard training; a big spike (2–3× normal) is also a warning, often heavy load or a bad reading. |
| HRV, past 7 days (average) | 15% | Same shape, compared with the same normal. One odd night can't carry the score. |
| Lowest heart rate asleep | 25% | Lower than normal helps a little (capped); higher hurts, up to 2.5 "usual spreads". A rise of 3+ bpm often means stress, illness, alcohol or a late meal. |
| Sleep, last 4 nights | 20% | 0.6 × last night + 0.4 × the three before, as % of what you needed; 85% is neutral. |
| Breathing rate | 5% | A rise of 1+ breath a minute can be an early sign of getting sick. A drop doesn't add anything. |

Each part is a z-score against your own normal: (today − your average) ÷ your usual spread. Spreads have floors (HRV 8%, resting HR 2 bpm, breathing 0.6/min), so a very steady month can't make a small blip look like a crash.

Before the average and spread are worked out, any reading more than 3 robust spreads (1.4826 × median absolute deviation) from the median is pulled in to that limit. Without this, one wild night (a bad reading, a sick day) would stretch "normal" for a whole month, and every real warning after it would look normal.

Combined: `score = 100 × Φ(z / 0.7 + 0.3)`, where Φ is the normal curve. A normal day lands around 60. One combined "usual spread" better gives about 90; one worse gives about 25.

Zones: green 67+, yellow 34–66, red under 34. Strain targets: green 14–18, yellow 10–14, red 5–10.

Why it's built this way:

- **Fitbit / Google Health Daily Readiness** uses HRV, resting HR and the past week of sleep. It flags HRV "much higher than usual" as a negative. Its bands are high 65+, moderate 30–64, low under 30. Activity was dropped as an input.
- **WHOOP Recovery** is HRV-led, plus resting HR, sleep and breathing rate, against your own baseline. Zones are green 67+, yellow 34–66, red under 34.
- **Oura Readiness** compares HRV balance (recent vs long-term) and resting HR "substantially higher **or lower** than usual". It also uses sleep, sleep balance over 2 weeks, temperature and activity balance.
- **HRV-guided training research** (Kiviniemi 2007; Plews & Buchheit; Vesterinen; Javaloyes 2020):
  - Daily HRV is noisy. A ~7-day average against a 1–2-month normal range is more reliable.
  - Going outside the normal range in **either** direction is a reason for caution. High HRV can mean parasympathetic overreaching (Le Meur 2013).
  - The usual decision rule: one low day changes little; 2–3 low days in a row means swap hard sessions for easy ones.

- **Misreads put right (24 Dec):** a long "awake" stretch (45 min+) in the middle of the night, with sleep before and after it, counts as light sleep when the heart rate says so: none for most of it (the sensor lost you) or no more than 5 bpm above your heart rate asleep the rest of that night (lying awake runs higher). It can't tell the stage, so it calls it light, as most of a night is. Waking at the start or end of the night is never touched. The Sleep page says how much was counted.
- **Misread nights (24 Dec):** on the Sleep page, "This night's misread" leaves last night out as if the watch wasn't worn: its sleep, HRV, lowest heart rate asleep, breathing rate, SpO2 and skin temperature don't count toward recovery or the sleep averages. The day's steps and calories stay. Undo puts it back.

## Body (what last night's signals say together)

Each night, five signals are compared with your normal: the median and robust spread (1.4826 × median absolute deviation) of the nights 4 to 33 days earlier. The last 3 days are left out so a few rough days don't become the new normal. Needs 7+ nights.

| Signal | A bit off | Well off |
|---|---|---|
| Breathing rate (up) | +0.5/min and 1.5 spreads | +1.0/min and 2.5 spreads |
| Skin temperature (up) | +0.5 °C and 1.5 spreads | +1.0 °C and 2.5 spreads |
| Resting HR (up) | +3 bpm and 1.5 spreads | +5 bpm and 2.5 spreads |
| HRV (either way) | 12% and 1.5 spreads | 25% and 2.5 spreads |
| Blood oxygen (down) | −1 point and 1.5 spreads | −2 points and 2.5 spreads |
| Time asleep (up) | +60 min and 1.5 spreads | |

Then the pattern is read together with what you did, and each possible reason gets its evidence:

- **Getting sick:** breathing rate and skin temperature up are the strongest early signs (both rose before symptoms in WHOOP's, Oura's and others' studies). Points: breathing 2–3, temperature 2–3, resting HR, HRV, oxygen and longer sleep 1–2 each, +1 if the night before was off too. It only counts with breathing, temperature or oxygen off, or resting HR and HRV off together. 3+ points: possible; 5+ with breathing, temperature or oxygen: likely. Skin temperature only shows up if the Fitbit shares it with Health Connect.
- **Recovering from yesterday's training:** resting HR up or HRV off, breathing normal, after a day with strain 14+, a gym day 120%+ of your usual, or muscular strain 12+.
- **A heavy week adding up:** HRV's 7-day average 10%+ below normal (or 25%+ above, which in hard training can mean deep fatigue) while this week's strain is 30%+ above the month's.
- **Short on sleep:** the same heart signs after under 75% of your need, or 2+ hours short over 3 nights.
- **Late meal:** the same, one night only, after last food past 9:30 PM.
- **Stress, alcohol or an injury:** heart signs clearly off with nothing above to explain them. After 3+ nights it's flagged more strongly: injuries and inflammation raise resting HR too.
- **Settling down:** after a sick-looking night in the last 10 days, which signs are back to normal and which aren't yet. A sign only counts as "still off" if it's off the same way it was when you were run down: HRV that dropped and is now above normal has bounced back.
- **Recovering well:** HRV up, resting HR normal (at most +1) or lower, breathing and temperature normal, also straight after being run down. HRV up on its own never counts as strain, stress or a late meal; only HRV down does. A single night 60%+ above normal gets a note that it may be a reading blip.

None of this is a diagnosis: it says the body is under some load and what fits best.

## Strain (0–21)

Heart rate load is Banister TRIMP: for each minute, `HRr × 0.64 × e^(1.92 × HRr)`. HRr is (HR − resting) ÷ (max − resting), and only minutes at 30%+ of reserve count.

The gym adds muscular load from the pod (sets × reps × weight, add-ons at 1 kg each), turned into the same units (× 0.25).

`strain = 21 × (1 − e^(−TRIMP / 110))`. It's logarithmic like WHOOP's, Borg-inspired 0–21 scale: each extra point takes more work. An hour at ~75% of heart-rate reserve comes to about 14.

Bands: light 0–9, moderate 10–13, high 14–17, all out 18–21.

Heart-rate zones are minutes at each share of max HR. Zones 2–3 build your base; 4–5 are hard efforts.

## Sleep

- **Need:** 7 h 30 min, plus up to 45 min after a hard day (+4 min per strain point above 10, today's full strain including the gym), plus half of what's still owed from the last 3 nights (max 60 min). Owed is the net shortfall against 7 h 30: a long night pays back a short one, so it really does reset as you catch up.
- **Tonight's lights-out:** tomorrow's wake-up minus need ÷ your sleep efficiency (last 7 nights; nobody sleeps 100% of the night) minus 15 min to fall asleep. Tomorrow's wake-up is your median wake time on that same weekday over the last 6 weeks (needs 2), else weekdays vs weekends, else the last 2 weeks. Tonight's need uses today's strain so far, so it moves through the day, and adds 30 min when Body says you're fighting something off (15 while settling). Never more than 45 min before your usual time of falling asleep (median, last 2 weeks): the hour or two before it is when the body clock pushes hardest to keep you awake (the wake maintenance zone, Lavie 1986; Strogatz et al. 1987), so going to bed earlier mostly means lying awake. What doesn't fit shows as "Won't fit" and stays as debt for the next nights.
- **Performance:** time asleep ÷ need.
- **Score:**

  | Part | Weight | How it counts |
  |---|---|---|
  | Hours vs need | 55% | |
  | Consistency | 15% | how close your bed and wake times are to the last 4 nights; −1% per minute of spread |
  | Efficiency | 15% | asleep ÷ in bed. 85% is the line for good sleep (National Sleep Foundation), scores 75; 90%+ scores full |
  | Deep | 8% | share of sleep. 5% or less scores 0, 15%+ full |
  | REM | 7% | share of sleep. 10% or less scores 0, 20%+ full |

  Deep and REM are scored separately because they do different jobs (deep: physical repair and growth hormone; REM: memory and mood), so lots of one can't hide too little of the other. They carry only 15% together because wrist trackers are least accurate at telling sleep stages apart, deep especially; one low night means little, a low week means more.

  Zones: 85+ optimal, 70–84 sufficient, under 70 poor.
- **Stages:** typical adults spend 13–23% in deep, 20–25% in REM, and about half in light.

## Body weight

- **Trend:** each day moves 10% of the way toward that morning's weigh-in (an exponentially weighted average, from the Hacker's Diet). Water, salt and food make the scale bounce. The trend is the number that matters, which is why it can say 56.6 while the scale said 56.4.
- **Rate:** a straight-line fit through the last 2 or 4 weeks of weigh-ins, in kg/week.
- **Daily swing:** how much a single weigh-in normally bounces around the trend. Changes smaller than this mean nothing.
- **Graph:** blue line = trend, shading = normal bounce, dashed = goal pace from the start of the range. Hold and slide to read any day.
- **Water, not fat (17 Dec):** a jump on the scale that stays, and that the food you logged can't explain, is read as water and gut contents, not fat. Fat can't come on that fast: 0.9 kg in a few days would take about 7,000 kcal over, and the logs either show that or they don't. The app fits the 10 days before and after each day with a line plus a jump, so a steady loss or gain isn't mistaken for one. A jump of 0.6 kg or more that at least 70% of the following days stay on counts. Whatever your logged food explains (above or below your usual intake, at 7,700 kcal a kg) still counts as real; only the rest is water. Only jumps up count (17 Dec review): a fast drop is either an earlier jump's water leaving or real, and read as new water it kept the plan cutting for weeks after the water had gone. The water comes back out as the scale returns to where it was before the jump, so water that leaves slowly isn't read as fat lost. Once the scale is back where it was, that jump is over: a later rise is new (eaten, or a new jump), not the same water coming back. On the newest days the latest weigh-in itself counts too, so water leaving today isn't taken out twice. The app looks back 110 days for jumps and food, so a jump stays known while its water can still be leaving. There's at most one jump every 2 weeks and 1.5 kg of water in all. Water doesn't stay water for good: if it hasn't come off 4 weeks after the jump, it's counted as real, a little more each day over the next 2 weeks so the plan doesn't change overnight (gut contents and water from a salty or upset spell come off within days to a few weeks, so by then it's likely real). The weight screen shows both dates. That switch is for the weight range only: the burn and the scale-based maintenance count weight that stays as real from the day of the jump, since that's when it came on. If it then leaves after all, it still comes out as the scale returns, so it isn't read as fat lost. Read as gained in January instead, it would take the maintenance down by up to ~190 a day for a month, on top of the range's trim. The burn estimate, the scale-based maintenance and the weight range's steering all work from the weigh-ins without the water. The weight screen shows how much is water and the trend without it; the graph and the scale card show the real scale. On simulated noisy weigh-ins (±0.3–0.4 kg a day), a flat 60 days got a false jump 1–6% of the time, a 0.9 kg jump was found at about its size about 85% of the time, and one eaten (7,000 kcal over) wasn't called water. Why it was added: from 28 Nov, three weeks of loose stools and bloating put about 1 kg on the scale. Read as fat, that took the maintenance down by about 275 a day and made the range steering take the full 250 cut.

## Gym

- **Add-ons:** 1 kg each. They count as weight everywhere: graphs, records, volume, one-rep max.
- **Est. one-rep max:** `weight × (1 + reps / k)`, with k per lift. Epley uses k = 30 for everything, but how many reps a kilo is worth differs by exercise: at 80% of max, about 9 reps on the bench press but about 13 on the leg press (Nuzzo et al. 2023, 269 studies), and a fixed k fits light and isolation lifts worst (2026 analysis of 303,000 logged sets).
  - Starting k: upper-body compounds 34, lower-body compounds 50, isolation 38.
  - Then learned from your sessions: every time the weight changed from one session to the next, how many reps you gained or lost says what a kilo is worth on that lift. k is the value that keeps est. 1RM steadiest across those changes, pulled toward the start value (session-to-session noise 2.5%, start value ±30%).
- **Heavier, fewer reps:** after a weight jump, the reps you'd expect if you were exactly as strong as last time: `k × (last 1RM ÷ new weight − 1)`. Within ¾ of a rep: on track; up to 2 short: normal; more: a big step for this lift.
- **What a step costs:** the same +1.25 kg is +15% on an 8 kg raise (about 6 reps) but +2% on a 62 kg pec dec (under 1). "Next time" says go heavier only when you'd still land in the rep range (top − 3) at the new weight; otherwise it says how many reps to build to first.
- **"Next time":**
  - If every working set hit the top of the rep range, go up one step, unless that step would drop you below the range on this lift (then build reps first).
  - If a set fell 3+ reps short of the range, build back to it.
  - Otherwise, add a rep per set.
- **Strength arrow:** change in your best set's one-rep max over about 3 weeks.
- **A lift's graph:** opens on strength (est. 1RM), which goes up with more weight or more reps. Under each point is the set behind it (8.3×11), so you can see which one moved. "Reps at top weight" charts reps alone.
- **A lift's headline:** from each session's strongest set: new best (heavier, or +N reps at the same weight), heavier, +N reps, down 3%+ in est. 1RM, no new best for 3+ sessions, or holding. Under it, strength against a week ago: the latest session at least 6 days before this one (or the first session, until there is one).
- **Workout vs last:** compared with the last workout of the same day type. A lift counts as stronger or weaker when its best one-rep max moved more than 1%.

## Food targets

- **Calories:** your scale-based maintenance once there are 10+ fully logged days over 2+ weeks; before that, today's Fitbit burn corrected by the scale (k). Plus the weight goal × 7,700 ÷ 7.
- **Today's burn so far → whole day:** the Fitbit's number so far, plus the rest of the day the way your days usually go: asleep at about BMR (55% of the day's average rate), awake at the rest of a typical day spread over waking hours. Bedtime and time in bed come from your last 2 weeks. Before you're up, the rest of the night counts as sleep (once last night's sleep has synced, its real wake time is used).
- **Protein:** 2.2 g per kg of trend weight (top of the range where more stops helping muscle gain; Morton et al. 2018).
- **Fat:** 20% of calories (low end of the 20–35% guideline), never under 0.8 g/kg.
- **Carbs:** everything left.
- **Fibre:** 14 g per 1,000 kcal (US Dietary Guidelines), never under 26 g (HPB's figure for men).
- **At home in Indonesia** (Settings → Where I am): a vegetarian version of the same day, cooked at home and weighed. Its base is about 2,260 kcal; the activity matching above moves it to what you actually burn there. Lunch is made fresh daily: 2 rotis (60 g atta) and one creamy sabzi made in one pot from 50 g dry whole urad dal, 230 g vegetables and 150 g tofu (half of it blended in instead of cream), with 1 tsp of butter, ghee or oil. Dinner is a bowl of 85 g dry red rice, 150 g sweet potato, 150 g tofu, 60 g tempeh and green chutney. Rice, dal and atta are weighed dry, which is easier and more exact than cooked. There's one whey shake a day in 250 ml skim milk, fresh coconut water in the morning, makhana (no banana) in the afternoon, and oats in the yoghurt bowl instead of Weet-Bix, with the same fruit days as in Singapore. Your labels (14 Dec): Sari Roti bread (100 kcal, 3 g protein a 37 g slice), Greenfields blueberry yoghurt (146 kcal, 3 g protein per 125 g) and skim milk (30 kcal, 3 g protein per 100 ml); the coconut water is fresh. About 2,330 kcal and 122 g protein before the daily aim adjusts it, with no psyllium needed. The Singapore products keep their own entries. Sport days get 125 g of dry rice in the dinner bowl. The same switch gives the home gym its own upper day (the incline bench on a plain Smith machine, the overhead press on a shoulder press machine, a cable reverse fly instead of the reverse pec dec, and the chest press machine instead of the pec dec; on the lower day a standing calf raise on both legs instead of the single-leg one on the leg press, and the leg curl lying, not seated) and its own lift history, so last time's weights, the BEST column, lift charts, records, the weekly report's lifts and next-time suggestions come from that gym's sessions only (the routine's own starting numbers are Singapore's, so they only count there; the first session at home still starts from them). Rep counting learns from every set, except that the lifts done differently at home (incline bench on a plain Smith machine, upper back row on a machine, the shoulder press machine, lat pulldown with another grip, the cable reverse fly, another rows machine) learn their own settings, so they never change how the Singapore versions are counted; range of motion and rep quality are always judged against that gym's own sets.
- **Matched to your activity, what you ate and your weight range (from 11–12 Dec):** each day the plan has an aim in kcal.
  - **Burn:** the base is a typical day lately: the Fitbit's median over the 14 days before, on your scale's terms (see Net calories). Today also adds extra burn straight away, once the projection is 150+ above that typical day (a morning run). Days with the watch off (under 1,000 steps) count as missing.
  - **Payback:** from that base it takes off what's still owed. Each fully logged day's deviation from its own plan (its net minus the net its aim asked for) is paid back over the next week: 30% the next day, then 20, 15, 12, 10, 8 and 5% (13 Dec; at 60/25/10/5 a big night out hit the plan's trim floor and the part past it was never paid back). Measuring the deviation, not the raw net, means a payback day isn't paid back again, so a big day comes back off in full. A big Sunday out and a football Monday roughly cancel. Days before the plan started (12 Dec) count as even, and days without a full log count as on plan. A day counts as fully logged with 1,200+ kcal and either lunch and dinner logged with 65% of its plan, or 90% of its plan (dinner out logged under Extras), so a forgotten dinner isn't read as a 700 kcal deficit and fed back.
  - **Singapore or home, day by day:** Settings → Where I am records the day of each change, and every past day keeps the plan it had (its trims, extras and what counts as fully logged). Home counts from 13 Dec.
  - **Weight range (56.5–57.5 kg, from 12 Dec):** a nudge toward the middle, 57.0, is added on top. It steers the weight trend the weight cards and graphs show (each day moves 10% of the way to that day's weigh-in), not single weigh-ins. Inside the range it closes the gap over about 3 weeks; outside it, over about 2. Either way it's at most 300 kcal a day, so at 57.4 the plan is about 150 lighter. A simulated year of noisy days, nights out and the plan's limits stayed inside the range.
  - **At most 300 over (17 Dec review):** no day's aim goes more than 300 kcal over its planned burn for catch-up and the weight range together; what's still to eat carries to the next days, the same as on the 250-under side. Extra activity that day adds on top.
  - **Today's extra burn, hour by hour (17 Dec review):** the app keeps the last 2 weeks' burn hour by hour, so it knows how much a usual day has burned by each time of day. Today's extra is only what's above that by now. Before, the usual day was spread evenly over the waking hours, so a usual morning gym session looked like +400 extra in the morning and shrank by about 30 kcal an hour. Until there are 5 days of hourly data it works the old way. With 2 hours' leeway for timing (18 Dec): the usual day's activity due in the next 2 hours (what a usual hour burns above a quiet waking hour, like the after-lunch walk), done early, isn't counted as extra, and the usual activity of the last 2 hours not done yet isn't counted as a quieter day. Extra outside the usual activity counts in full straight away. The Net tab's scale card says whether the hour-by-hour history is loaded. If the app's saved copy is missing it, it re-reads it straight away (at most every 6 hours). A background run that crosses midnight works yesterday out with yesterday's full day and doesn't save its ask (18 Dec review). Weigh-ins are read for 70 days, plus 70-120 days back on their own, for the water look-back.
  - **Calories you enter for a logged activity (26 Dec):** for something the watch missed (surfing with it off, say), log the activity with "Calories burned". Only the part above what the watch logged over the same time is added to that day's burn: with the watch off it logs your resting burn (about 1 kcal a minute, from your night hours), and with it on it has already counted the activity, so little or nothing is added. What the watch logged is never taken as less than resting, since it can sync late, and it's re-read for 3 days. Today, the added calories count in full straight away, outside the 2-hour leeway. Deleting the activity takes them off again.
  - **"That's all I ate" (27 Dec):** a day counts as fully logged with lunch, dinner and 65% of its plan, or 90% of its plan. A day with 1,200+ kcal logged that misses this shows grey on the Net tab, with a button to count it as it is (last 7 days). It then goes into the averages, maintenance and payback like any other day: eaten under its plan, the next days get that food back.
  - **Judged on what was shown (17 Dec review):** each day's ask (aim minus planned burn) is saved as the app shows it, and the payback judges a past day against that. Worked out again later, a past day's aim moves with anything learned since (water found, a new maintenance), so a day eaten exactly to plan was counted as owed.
  - **At most 250 under (14 Dec):** no day's aim goes more than 250 kcal under its planned burn (about 10%), for the recomp: muscle gain suffers on big single-day deficits (gains are blunted from about 500 a day under; Murphy & Koehler 2022), while fat loss follows the week. What's owed that doesn't fit carries to the next days rather than being dropped; the weight range's nudge is worked out fresh each day, so above the range the weight comes down a little more slowly.
  - **Limits:** the aim is kept within what the plan can serve that day. Past its biggest trim or extra, the rest isn't owed again; the weight range takes care of it over time.
  - **What changes:** carbs only, never protein or fat, and never the coconut water. Weighed foods change in 5 g steps, counted foods come or go whole.
    - Singapore, less: the afternoon makhana, the afternoon honey, the afternoon bread, the 9 PM bowl's oats, then the breakfast honey (up to about −410). Before 17 Dec it was Weet-Bix in both places.
    - **Home shake from 18 Dec:** 32 g whey and 5 g creatine in 250 ml Ultra Milk UHT instead of skim milk (label per 250 ml: 110 kcal, 8 g protein, 13 g carbs, 3 g fat, 2 g fibre): +35 kcal, +0.5 g protein and +3 g fat a day; the plan's carbs absorb it. It's its own food, so shakes logged before keep their skim-milk numbers.
    - **Singapore from 17 Dec:** 30 g makhana in the afternoon snack (with the bread and honey) instead of 30 g Weet-Bix, and 30 g FairPrice Rolled Oats in the 9 PM bowl instead of the Weet-Bix (label per 100 g: 388 kcal, 14.5 g protein, 60.4 g carbs, 7.7 g fat, 8.5 g fibre; $4.80 a kg). Same calories within ~10 kcal and a little more protein; wheat is a common bloating trigger, oats are usually gentler. Days before 17 Dec keep their plan.
    - Singapore, more: chicken rice instead of mixed rice (once at least three quarters of that swap is wanted), up to 60 g more oats in the bowl (Weet-Bix before 17 Dec), another banana and another slice of bread with honey in the afternoon, then extra rice at dinner (up to about +790).
    - Home, less: a little from each of the makhana, the bowl's oats, sweet potato (down to 50 g) and dinner rice (down to 70 g dry), 5 g at a time, each giving up about as much as the others, so every meal stays; only then the breakfast honey and bread, since they fuel the morning session (up to about −510).
    - Home, more: the bigger rice bowl, up to 3 more rotis, another banana, then the 9 PM bowl's oats up to 60 g (21 Dec: once lunch is eaten the rotis can't come, so a big day had nowhere else to go).
  - **Where it shows:** the Log tab's Plan table shows what you've had (✓, greyed) and what's still to come at each meal (a dish of parts, like the dinner bowl, lists what goes in it, weighed, with any trims), the aim and the day before's net; its Day total is the two together. The calorie target at the top is the same aim, and under the date "Aim ±N kcal vs your usual burn" is how far today's aim is from a usual day's burn: the payback, the weight range and today's extra burn (18 Dec: so a walking day's extra rotis show in it) (before 17 Dec it was against the menu's total, which read +357 on a day asking about +200). The card's carbs target is the day's plan as planned; its fat ceiling is the plan's fat or 30% of calories, whichever is more (20% is the guideline's floor, not a ceiling), and protein stays 2.2 g/kg, so it says so when a meal out leaves you short ("add a shake or a Meiji"), fat goes over, or the day lands over the aim with nothing left to trim (the rest comes off the next few days).
  - **Net tab:** "Net calories today" judges food against the plan. "On plan ✓" means eating exactly the plan lands there ("a lighter/bigger day by design" when the plan itself asks for less or more than your usual burn: payback or the weight range, not a quiet day). After 9 PM with lunch or dinner still unlogged it says so instead, and the night notification asks you to log it rather than saying "nailed it". "Eat about N more" or "N over today's plan" appear only when the food differs. A quieter day than the plan assumed gets its own line, since that part is what the next days pay back.
  - **Elsewhere:** the Today tab, the widget, the evening and night notifications and the two-week bars use the same numbers.
  - **Rest of the plan:** counted item by item. Something logged in a slot that isn't on its plan (another dish, a photo, a custom entry) stands in for that slot's planned food by name first ("Bread" from another packet covers the planned bread), then by calories, biggest planned item first, each covered when at least half of it is matched (a photo of the whole meal covers the meal; an 80 kcal kopi at lunch is on top of the salad), except in the afternoon snack: anything else logged there (a protein brownie, a drink) is on top, so the planned snack stays and the day's gap trims it; in the bowl, another fruit stands in for the planned fruit and a photo for the whole bowl. A meal out logged under Extras (a photo or custom entry of 400+ kcal) stands in for lunch if logged before 4 PM, else dinner, when that meal has nothing logged. Extras (another banana, more rotis) never stand in for anything: logging the extra rice before the chicken rice leaves the chicken rice to come.
  - **Rolling (13 Dec):** what you've logged is done. The day's gap is the aim minus what you logged and what's still to come, and it's filled or trimmed item by item from food you haven't had: logging the coconut water leaves the rest of breakfast to trim, and food a trim took off stays off. Food is only added to a meal that's still open: one you haven't started, or started under 45 minutes ago with no later meal logged (the snack doesn't count, since anything gets logged there any time) (so extra rice planned with the chicken rice stays there while you log it). If the aim rises at 1:45 PM after a walk, the extra goes to the snack, dinner or bowl, never to the lunch you had at 12:30. The afternoon snack never closes, since it's eaten whenever. What's left of a meal you started counts as skipped once a later meal is logged (the coconut water you didn't have, once the shake is in), and its calories go to the meals still ahead; a meal with nothing logged at all stays on the plan. Following the plan tap by tap lands within about 60 kcal of the aim, every aim the plan can serve, every day, both plans (tested).
  - **Refresh:** today's aim is recomputed every minute while the Food tab is open. After midnight the Food tab and today's log move to the new day, whichever refresh runs first; dinner, the bowl or supplements logged before 4 AM go to the day before. Past days' Plan tables show only what was eaten.
  - **New routine:** because the base follows the last 14 days, the plan settles to a new routine, like the holiday at home, within a week or two.

**Net calories on the scale's terms (12 Dec).** Once the scale gives a maintenance (what you logged minus what the weight trend stored, last 4 weeks, with 10+ logged days), each day's burn is the Fitbit's number scaled so the last 4 weeks average exactly that. The daily bars, the two-week average, today's target and the meal plan all use it, so they agree with the scale. The filter's k on its own moves slowly and is held to 0.8–1.25. In December it stopped at the floor, with the bars showing −41 a day while the scale showed +512. The gap covers a Fitbit that reads high and any food that isn't logged; the app can't tell those apart, and for staying even it doesn't need to. The scale card shows both windows: the last 2 weeks (scale and logs can differ, since a quick jump such as water only moves the 4-week figure slowly) and the last 4 weeks (the same number for both, since burn is set from them).
- **"Move more" suggestions:** only the extra burn counts. Running ~0.9 kcal per kg per km on top of resting; football 7 METs and badminton 5.5 METs (Compendium of Physical Activities), minus the 1 MET you'd burn sitting anyway.

## What affects your recovery

Next-morning recovery on days with vs without a habit. Needs 5+ days each way. "Clear" only when the difference is more than 2.5 × its uncertainty: seven habits are tested at once, so the usual 2 would flag a fluke about 1 time in 4. Sleep tea (from 2 Dec) is one of them: nights with it against nights without, which until you skip it means after starting against before, so read it with that in mind.

## Rep counter

- **What it counts:** reps from the pod's motion. It picks the signal that repeats most cleanly, then counts swings with hysteresis.
- **Learning:** from every corrected set. Each exercise gets its own settings after 3. Warm-ups learn separately, because they're lighter and quicker.
- **New pod:** pod v2 sits differently on the wrist (new case, new sensor), so its sets count 3× in the learning. Settings learned on the prototype carried over better than starting again: on the first pod v2 day they missed 36 reps across 21 sets, against 103 for settings fitted on pod v2 sets alone (`PodV2CountTest`).
- **Rep quality (Q):** 60% range of motion, 25% speed against the set's first reps, 15% steady tempo. Full range (100%) is the median of your last 6 **working** sets of that lift (each set's top 3 reps). Warm-ups are left out because a light set moves further than a heavy one, and once there are two pod v2 sets the prototype's sets are left out too. Warm-ups are scored against their own best reps.
- **Stop-button reach:** reaching for the phone is cut off at the end of the set: a short burst of movement under about 1.6 s, after the set has gone still for 0.3 s or more.
- **Hands off the bar:** racking, letting go and reaching for the phone with no still moment in between can look like 1–3 extra reps. They're nothing like the set's reps, so the last "rep" is dropped while it's 2.5× the size of a typical rep in the set, or 1.3× the size in 0.85× the time. Needs 4+ reps and never goes below 3.

## The pod (v2)

- Asleep unless a workout is open: the app switches it into gym mode when a set's countdown starts, and back to
  sleep when you finish the workout (or by itself 5 min after the app goes away, or 45 min after the last set).
- It buzzes once when rest is over and twice when a set starts.
- The phone only stays connected while the gym part of the app is open or a workout is running (then a few seconds
  more to copy the recordings): a phone holding the link all day was most of the pod's battery use.
- Tap it twice (two quick knocks on the case) to end the set: the sensor's own tap detector, on only in gym mode.
  A short buzz says it took.
- After a workout the app copies the pod's full-rate recordings (100 Hz) to the phone and then clears the pod.
  Settings, "Export pod recordings", saves them as a zip in the same layout as the laptop dumps.
- The live stream and the rep counter are the same as on the prototype, so everything learned on it carries over (pod v2 sets just count more, see Rep counter).
- It's sealed, with no reset button: a crash restarts it at once, and a 15 s watchdog restarts it if the firmware ever
  hangs. Either way it notes what happened in a corner of memory that survives the restart, and Settings shows it
  under "Pod" (how long it's been running, why it last started, and what ended the run before).
- Putting it on the charger restarts it (one buzz) unless the app is connected, and it restarts itself after 3 hours
  without the app: whatever state its Bluetooth gets into, there's always a way back.
  First flash and updates: `firmware/pod/BRINGUP.md`.

## Google Health extras

Optional, on top of Health Connect: "Connect Google Health" in the Fitbit data check (Today, tap the Fitbit status). It signs in
to the Google Health API (the old Fitbit Web API) read-only, through a personal Google Cloud project in testing mode, so Google
asks you to approve again about once a week. It adds:

- **Blood oxygen**, nightly average and low (Fitbit doesn't share it with Health Connect): Body's oxygen sign.
- **VO2 max**, for run strain from pace.
- **HRV through the night (1 Jan)**: the recovery score's HRV is the log average of all the night's readings. Fitbit's number is
  the middle reading, which flips when readings sit at two levels (his: ~15-20 and ~80-130) and the low ones pass half the
  night. Used once 10 nights have it and the latest night has synced, for every night at once; otherwise Fitbit's for every
  night, so "normal" never mixes the two. The number differs from the Fitbit app's.
- **Share readings (1 Jan):** on the Recovery page under heart rate variability: the last 10 nights' readings as text, one by one,
  zeros and empty ones included, from Health Connect and Google Health, next to Fitbit's nightly number.
- **Second-by-second heart rate** for activities Health Connect doesn't cover.

## Meals from a photo

"+ 📷 photo" on any meal: GPT (your key and model) lists each part of the plate with its grams, protein, carbs, fat and fibre. You can describe it first (optional: what it is, where it's from, such as a Singapore Airlines meal or home cooking, how much, how it was cooked, anything the photo can't show). GPT uses where it's from for the usual recipe and portion, and trusts your words over the photo where they differ. Change the description after an estimate and "Update with this" runs it again.
Calories are worked out from those (4/4/9 + 2 per g fibre), so they add up. Before your photo it's shown worked examples:
photos of your regular meals with their agreed breakdowns (mixed rice, chicken rice, the salad bowl), plus the last 4 meals you
logged from a photo with the grams you confirmed. It's told your past portion corrections too. It runs 3 times at once and keeps
the middle answer (the spread is shown if it's big), and may ask up to 2 things a photo can't show. If the plate is one of your
regulars, your usual is shown next to it, with "Log my usual". Change any grams before adding: the change is remembered.

## Auto-end

A set stops itself when the motion changes, not after a pause (a long breather at lockout is still the set):

- **Racking:** a last "rep" far bigger than the set's own reps (or bigger and quicker), once it's 0.6 s past.
- **Hands off / arms down / reaching for the phone:** the wrist ends up at an angle it never reached during the
  set's reps (30° beyond that range) and stays there 0.6 s. Lifts that swing the wrist a lot need a bigger change.

It needs 3 reps first, and the set is cut where the change began, so it never costs a rep. "Keep going" gives
2 s to cancel; it won't stop again until another rep. Every saved set is replayed through it: a lift where it
would ever have stopped a set before its last rep keeps auto-end off. Off for one-arm lifts and lifts the pod
doesn't count. Reference: `python/repcount/set_end.py`.

## Your week

Monday to Sunday (or to today), each number next to the week before. Opens from Today; on Monday morning a notification sums up the week that ended.

- **Training:** gym sessions, working sets, volume (add-ons included, one-arm lifts ×2), average daily strain.
- **Lifts:** each lift's best set this week against your last session before the week, in est. 1RM with the lift's own k. "New best" when it beats everything before.
- **Recovery:** average score, green/yellow/red days, HRV (geometric mean) and resting HR against the 30 days before the week.
- **Sleep:** asleep and needed per night, nights that met 95% of the need, sleep score, usual bedtime and its spread.
- **Food:** fully logged days only. Calories, protein, carbs, fat and fibre against each day's own targets.
- **Weight:** trend change over the week against the goal pace, and weigh-ins.
- **Body:** nights with one sign well off or two a bit off.
- **What to change (at most 4, most important first):**
  1. Lighter week if 3+ red days or HRV 10%+ below your month.
  2. Earlier bedtime if 30+ min short a night, or steadier bedtimes if they spread more than ±45 min.
  3. Protein under 90% of target: how many more shakes.
  4. Log full days if under 3.
  5. Weight off the goal pace by 0.2+ kg/week: the kcal a day to change.
  6. Fewer gym sessions than your usual (last 4 weeks).
  7. Two or more lifts not moving.
  8. Fibre under 85% of target.

## Garden

Level n starts at 100 × n(n−1)/2 points.

| Plant | Points |
|---|---|
| Study and work | 1 per focused minute; the timer pauses while you're in other apps |
| Gym | 60 + 3 per working set |
| Sports | strain × 6 per game or run. Walks get a third of that, 20 a day at most |
| Sleep | 60 / 40 / 20 by sleep score zone (85+ / 70–84 / under 70), +20 for green recovery |
| Mind | 10 for planning, 15 per main task done, 25 for reflecting, 1 per minute read (90 a day at most), 50 per book finished |

## Crashes
The 28-29 Dec crashes: a surf logged with the watch off has no heart rate, so every open asked Google for it again, and when Google turned the time filter down every reading since the surf was held in memory. Now only the wanted readings are held, Google is asked only within a day of an activity (never for one with calories entered), and the report lists what the app was doing and the memory in use.
Heart rate is read one day at a time (29 Dec): all 90 days at once ran the app out of memory. The daily re-read covers the last 16 days; older days stay as saved.
The last 5 crashes and failed background jobs are kept on the phone (Settings, Crash report, Share). A background job that fails (a Fitbit read, say) stops on its own without closing the app. After 2 crashes in 3 minutes the app opens to the report instead, with "Open anyway".

## Sources

- Fitbit / Google Health Daily Readiness: https://support.google.com/googlehealth/answer/14236710
- Oura Readiness Score: https://ouraring.com/blog/readiness-score/
- WHOOP Strain: https://www.whoop.com/au/en/thelocker/how-does-whoop-strain-work-101
- WHOOP Strain, independent breakdown: https://the5krunner.com/2022/05/24/whoop-strain-everything/
- HRV-guided training history (Altini): https://marcoaltini.substack.com/p/a-brief-history-of-heart-rate-variability
- HRV-guided training rules: https://www.athletedata.health/guides/hrv-guided-training
- Sleep quality indicators (NSF, Ohayon 2017): https://sleepreviewmag.com/sleep-health/prevailing-attitudes/good-quality-sleep-national-sleep-foundation-provides-guidance/
- Sleep stage norms (Ohayon 2004 meta-analysis): https://www.med.upenn.edu/cbti/assets/user-content/documents/carskadonmeta-analysisresleepnorms.pdf
- HPB fibre recommendation: https://www.healthhub.sg/live-healthy/more-fibre-for-a-fit-and-fabulous-you
