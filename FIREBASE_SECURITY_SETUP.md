# Firebase guest and Admin access

The guest website must use the callable Functions in `functions/` for hotel display data, availability checks, and booking creation. It must not read `hotels/{hotelId}/bookings` directly. The rules also protect the legacy top-level Admin data paths used by older app versions.

## Before deploying

1. In Firebase Authentication, enable the Anonymous sign-in provider. The guest website uses an anonymous session for callable requests; Google and email sign-in remain available for guest profiles.
2. In Firebase Authentication > Users, copy the UID for each authorized Admin account.
3. In Realtime Database, add each authorized UID under `adminAccess` with a boolean `true` value. For example:

   ```json
   {
     "adminAccess": {
       "AUTHORIZED_ADMIN_UID": true
     }
   }
   ```

   Replace the placeholder with the actual UID. This path is not writable by client apps.
4. From the repository root, install Functions dependencies and deploy Functions first:

   ```powershell
   Set-Location functions
   npm install
   Set-Location ..
   firebase deploy --only functions
   ```

   Deploy the updated guest website after the functions are available.
5. After the updated guest website is live, deploy the Realtime Database rules:

   ```powershell
   firebase deploy --only database
   ```

   The rules deny direct client access by default. Allowlisted Admins retain access to Admin data; guests use only the callable endpoints.

Cloud Functions deployment requires the Firebase project to have billing enabled. Do not publish the rules before adding the Admin UID(s), or Admin clients will be denied access. Do not re-enable root-level public `.read` or `.write`.

The Android phone/username login currently looks up Admin and staff profiles directly before sign-in. These rules intentionally prevent that unauthenticated lookup to protect profile data. If that login method is in use, migrate it to an authenticated, phone-verified server lookup before publishing the rules; Admin email/password and Google access remain controlled by the UID allowlist.
