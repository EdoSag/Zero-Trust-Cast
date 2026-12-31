import 'package:flutter/material.dart';
import 'package:zero_trust_core/zero_trust_core.dart';

/// Cast's accent in the suite (crimson). The brand seed (indigo) is shared
/// by every app.
const Color castAccent = Color(0xFFE11D48);

/// Cast in the suite. Not in the core's `ZtSuite` list yet, so the other
/// apps don't link to it before it is released.
const ZtSuiteApp castSuiteApp = ZtSuiteApp(
  appId: 'cast',
  name: 'Cast',
  tagline: 'Your phone\'s screen on your TV, over your own Wi-Fi',
  icon: Icons.cast_outlined,
  accent: castAccent,
  androidPackage: 'dev.sagron.zerotrustcast',
  hasAccount: false,
);

const ZtAppConfig castAppConfig = ZtAppConfig(
  appId: 'cast',
  displayName: 'Zero-Trust Cast',
  accent: castAccent,
  // Nothing to lock: there is no account and no vault.
  autoLockAfter: null,
);

/// Cast has no account: the picture goes from the phone to the TV on the
/// home network, and nowhere else. The shared settings screen then shows
/// only what needs no account (language, theme, the app's own rows,
/// About), as in ZT Doctor.
class NoAccountBackend implements AccountBackend {
  const NoAccountBackend();

  @override
  String? get currentUserId => null;

  @override
  String? get currentEmail => null;

  @override
  Future<void> signOut() async {}

  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw StateError('ZT Cast has no account');
}
