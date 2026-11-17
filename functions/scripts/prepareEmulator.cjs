// Local emulators must never fetch the production Gemini key automatically.
const fs = require('node:fs');
fs.mkdirSync('.emulator-data', { recursive: true });
try {
  fs.writeFileSync('.secret.local', 'GEMINI_API_KEY=emulator-placeholder\n', { flag: 'wx', mode: 0o600 });
  console.log('Created an emulator-only assistant placeholder. No production key is required.');
} catch (error) {
  if (error.code !== 'EEXIST') throw error;
  console.log('Existing local secret configuration was preserved.');
}
