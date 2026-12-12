# AiBrowser

## Firebase sign-in and profile sync

- The Android application ID is `com.rugnath.aibrowser`. Keep `app/google-services.json` registered to this application.
- In Firebase Console, enable **Authentication > Sign-in method > Google** and add the app's signing certificate SHA fingerprints.
- Download the updated `google-services.json` after enabling Google. It must include the OAuth web client (`oauth_client` with `client_type` 3); Credential Manager uses its generated `default_web_client_id` resource.
- Create the Firestore database and publish the root `firestore.rules` rules in **Firestore Database > Rules**. Users can access only `/users/{their Firebase UID}`.
- Google sign-in uses Firebase Authentication and does not use SMS OTP. Guests can skip sign-in and open the browser directly.
- `AuthManager` owns Credential Manager, Firebase Authentication, and Firestore profile sync. It allows accounts not yet authorized for the app and retries with the Google sign-in option if no credential is available.
- Firebase Spark includes limited free Firestore usage. Usage beyond the plan's quotas may require a billing-plan change.

On successful Google sign-in, the app writes the user's UID, display name, email, photo URL, provider, and update timestamp to `/users/{uid}`.
