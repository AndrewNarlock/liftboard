const { existsSync } = require('fs');

/**
 * Adds the Firebase config file for Android pushes (docs/adr/0017) to the settings in `app.json`.
 *
 * The file is kept out of git (it carries a Google API key). On EAS it comes from the file
 * environment variable `GOOGLE_SERVICES_JSON`; locally from `google-services.json` next to this
 * file, if it is there. Without either, the app builds and runs, but Android cannot get a push token.
 *
 * @param {{ config: import('expo/config').ExpoConfig }} context the settings from app.json
 * @returns {import('expo/config').ExpoConfig} the settings with the Firebase file, when there is one
 */
module.exports = ({ config }) => {
  const local = './google-services.json';
  const googleServicesFile = process.env.GOOGLE_SERVICES_JSON ?? (existsSync(local) ? local : undefined);
  return {
    ...config,
    android: {
      ...config.android,
      ...(googleServicesFile ? { googleServicesFile } : {}),
    },
  };
};
