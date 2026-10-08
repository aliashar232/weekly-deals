/** Runs inside `firebase emulators:exec`, which sets the emulator host variables. */
module.exports = {
  testEnvironment: "node",
  testMatch: ["<rootDir>/test/**/*.test.ts"],
  transform: {
    "^.+\.ts$": ["ts-jest", { tsconfig: "tsconfig.dev.json" }],
  },
  testTimeout: 30000,
};
