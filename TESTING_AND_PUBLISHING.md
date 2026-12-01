# Shikorr Android App — Testing & Publishing Guide

## 1. Logo & Branding Customization
The app uses `app/src/main/res/drawable/img_shikorr_logo.jpg` and the generated mipmap launcher icons as a placeholder monogram. Before publishing to Google Play, replace them with your official `shikorr.com` logo:
1. Replace `app/src/main/res/drawable/img_shikorr_logo.jpg` (or `.png`) with your official Shikorr logo (square 512x512 or 1024x1024 with solid background).
2. Update `app/src/main/res/drawable/ic_launcher_background.xml` hex `#161E29` and `app/src/main/res/values/colors.xml` (`shikorr_brand_dark`) to match your logo background hex.
3. Regenerate `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` and `ic_launcher_round.png`.

## 2. Verification Checklist (Real Device / Emulator)
Install the debug APK (`gradle :app:assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`) and verify each flow against `https://shikorr.com`:
- **Homepage & Branding**: Confirm `https://shikorr.com` renders identically to mobile Chrome in both Bangla and English.
- **Customer Login & Session Persistence**: Sign in with a customer account, force-close the app from Recent Apps, reopen it, and confirm the Laravel session cookie keeps the user logged in.
- **Reseller Login & Permissions**: Log in as a reseller, verify reseller pricing, reseller dashboard, orders, and earnings load directly from Laravel.
- **Product Pages, Variations & File Uploads**: Browse categories, switch product variations/galleries, and test image/file upload inputs (e.g., profile photo, review photo, or reseller document).
- **Cart, Checkout & Payment Redirects**: Add items to cart, proceed through checkout, and confirm payment gateway redirects (e.g., bKash, SSLCommerz, Nagad) complete and return to `https://shikorr.com`.
- **Android Back Button**: Navigate several pages deep, press the system Back button/gesture to walk back through WebView history, and press Back on the root page to exit cleanly.
- **Offline & Retry**: Enable Airplane Mode, open or navigate the app, verify the native offline screen appears, turn connectivity back on, and tap **Try Again** (or wait for auto-reload).

## 3. Optional Laravel-Side Configurations
No Laravel changes are required for core browsing, login, reseller features, cart, or checkout. Two optional Android integrations require server-side files when you decide to enable them:
1. **Verified Android App Links (`autoVerify="true"`)**: Host `https://shikorr.com/.well-known/assetlinks.json` in your Laravel `public/.well-known/assetlinks.json` containing your release signing certificate's SHA-256 fingerprint so links to `https://shikorr.com/...` open directly in the app without a browser chooser dialog.
2. **Push Notifications (FCM)**: When ready to send order/promo push notifications from Laravel, connect Firebase Cloud Messaging (`google-services.json` + `FirebaseMessagingService`) and implement `PushMessagingGateway` in `com.example.notifications`, passing target URLs via `NotificationRouter.EXTRA_TARGET_URL`.

## 4. Building Release APK / AAB for Google Play
1. Configure a release upload keystore (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) or use Android Studio's **Build -> Generate Signed Bundle / APK**.
2. Build an Android App Bundle (`.aab`) for Google Play:
   ```bash
   gradle :app:bundleRelease
   ```
3. Upload the `.aab` in Google Play Console, complete the Data Safety declaration, and verify App Links in Play Console -> Deep Links.
