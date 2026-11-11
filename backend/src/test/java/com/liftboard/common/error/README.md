# Tests for common/error

`ErrorFormatTest` is the important one: it drives a test-only controller through the real security
filters and checks that each kind of failure (validation, unknown field, bad JSON, wrong type,
404, 405, 415, our own `ApiException`, an unexpected exception) leaves in the shared format and
leaks nothing internal. Add a case there whenever a new kind of failure becomes possible.

The other files are plain unit tests of one class each.
