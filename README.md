# FF Arena (free Spark plan)
1. Firebase: enable Email/Password, create Firestore.
2. Firestore > Rules: paste firebase/firestore.rules and Publish.
3. Put google-services.json in player_app/app/.
4. Push to a private GitHub repo, then Actions > Player APK.

Admin work is manual in the Firebase console: set registration status,
update approvedCount, add private/room and leaderboard entries.
Not included: screenshot upload, push notifications, admin app.
Not compiled or tested yet.
