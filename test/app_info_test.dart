import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:zerotrust_cast/app_info.dart';

void main() {
  test('the version shown in the app is the one in pubspec.yaml', () {
    expect(
      File('pubspec.yaml').readAsStringSync(),
      contains(RegExp('^version: $appVersion\\+', multiLine: true)),
    );
  });

  test('the app never carries cryptography_flutter', () {
    // It breaks the shared core's key derivation in the other apps, and
    // the rule is the same for every Zero-Trust app.
    expect(
      File('pubspec.lock').readAsStringSync(),
      isNot(contains('cryptography_flutter')),
    );
  });

  /// The permissions a manifest asks for and the ones it takes out of
  /// what the libraries bring.
  ({Set<String> asked, Set<String> removed}) permissions(String path) {
    final lines = RegExp(
      r'<uses-permission[^>]*android:name="([^"]+)"[^>]*>',
    ).allMatches(File(path).readAsStringSync());
    bool takesOut(RegExpMatch m) => m.group(0)!.contains('tools:node="remove"');
    return (
      asked: {
        for (final m in lines)
          if (!takesOut(m)) m.group(1)!,
      },
      removed: {
        for (final m in lines)
          if (takesOut(m)) m.group(1)!,
      },
    );
  }

  test('the app asks only for what showing the screen on a TV needs', () {
    final main = permissions('android/app/src/main/AndroidManifest.xml');
    expect(main.asked, {
      // The TV fetches the page and the picture from the phone.
      'android.permission.INTERNET',
      // To find the phone's address on the home network.
      'android.permission.ACCESS_NETWORK_STATE',
      // Capturing the screen runs as a foreground service with a
      // notification that stops it.
      'android.permission.FOREGROUND_SERVICE',
      'android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION',
      'android.permission.POST_NOTIFICATIONS',
      // Keeps the Wi-Fi awake while casting.
      'android.permission.WAKE_LOCK',
      // The sound other apps play. Android files it under recording audio,
      // and the service that takes it under the microphone; the app never
      // opens the microphone.
      'android.permission.RECORD_AUDIO',
      'android.permission.FOREGROUND_SERVICE_MICROPHONE',
    });
    expect(main.removed, contains('android.permission.USE_BIOMETRIC'));
  });

  test('the debug builds ask for nothing more than the internet', () {
    for (final kind in ['debug', 'profile']) {
      final manifest = permissions('android/app/src/$kind/AndroidManifest.xml');
      expect(
        manifest.asked.difference({'android.permission.INTERNET'}),
        isEmpty,
        reason: kind,
      );
    }
  });

  test('the TV page fetches nothing from anywhere but the phone', () {
    final page = File(
      'android/app/src/main/assets/tv/index.html',
    ).readAsStringSync();
    expect(page, isNot(contains('https://')));
    expect(page, isNot(contains(RegExp(r'src="(http|//)'))));
  });
}
