// Runs before each test file.

afterEach(() => {
  // A test that replaces global.fetch must not leak its fake into the next test.
  jest.restoreAllMocks();
});
