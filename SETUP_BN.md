# ZAYA key system - setup (একবারই করতে হবে)

## ১. Firebase বানাও (ফ্রি)
1. console.firebase.google.com এ যাও → **Add project** → নাম `zaya` → Google Analytics বন্ধ রাখো।
2. বামে **Build → Realtime Database → Create Database** → লোকেশন **Singapore** → **Locked mode** বেছে নাও।
3. **Rules** ট্যাবে `admin/firebase_rules.json` ফাইলের পুরো লেখা পেস্ট করে **Publish** চাপো।
4. **Data** ট্যাবের উপরে যে লিংকটা দেখাচ্ছে (`https://....firebasedatabase.app`) সেটা কপি করো।

## ২. অ্যাপে দুটো লিংক বসাও
`app/src/main/java/com/example/soundboard/Config.kt` ফাইলে:
- `TELEGRAM_URL` = তোমার টেলিগ্রাম চ্যানেল/গ্রুপের লিংক
- `FIREBASE_DB_URL` = ধাপ ১.৪ এর লিংক (শেষে `/` দেবে না)

## ৩. কী বানানোর টুল সেট করো (নিজের কম্পিউটার/Termux এ)
1. Firebase → ⚙ **Project settings → Service accounts → Generate new private key**। ফাইলটা `admin/service-account.json` নামে রাখো। **এটা কাউকে দেবে না, GitHub এও তুলবে না।**
2. `admin/admin_config.example.json` কপি করে `admin_config.json` নাম দাও, ভেতরে `db_url` বসাও।
3. `pip install google-auth requests`

## ৪. কী বানাও
```
cd admin
python zaya_keys.py gen 100 --days 3 --upload   # ১০০টা কী বানিয়ে সরাসরি আপলোড
python zaya_keys.py status                       # কোনটা ব্যবহার হয়েছে, কতক্ষণ বাকি
python zaya_keys.py revoke ZAYA-XXXX-XXXX-XXXX   # কী বাতিল
```
`admin/generated/keys_*.txt` ফাইলে কীগুলো থাকবে, ওগুলো তুমি ক্রেতাদের দেবে।

## কীভাবে কাজ করে
- কী প্রথমবার যে ফোনে দেওয়া হবে সেই ফোনের ID এর সাথে বাঁধা পড়ে যাবে। অন্য ফোনে দিলে "onno phone e use hoye gese" বলবে।
- ৩ দিনের গণনা শুরু হয় অ্যাক্টিভেটের মুহূর্ত থেকে, সময় নেওয়া হয় Firebase সার্ভার থেকে, তাই ফোনের ঘড়ি বদলে লাভ নেই।
- প্রথম অ্যাক্টিভেটে ইন্টারনেট লাগবে। অ্যাপ খোলা থাকলে ৫ মিনিটে একবার সার্ভারে মিলিয়ে দেখে, `revoke` করলে সেটা ধরা পড়ে।
