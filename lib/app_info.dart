/// The version shown in Settings. test/app_info_test.dart keeps it the
/// same as the one in pubspec.yaml.
const String appVersion = '0.0.2';

/// The build number, given by the release build.
const String appBuild = String.fromEnvironment('ZT_BUILD', defaultValue: 'dev');
