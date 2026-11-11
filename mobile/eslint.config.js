// https://docs.expo.dev/guides/using-eslint/
const { defineConfig } = require('eslint/config');
const expoConfig = require('eslint-config-expo/flat');

module.exports = defineConfig([
  expoConfig,
  {
    // Generated or build output: never linted, never edited by hand.
    ignores: ['dist/*', 'coverage/*', '.expo/*', 'src/api/schema.d.ts'],
  },
]);
