import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:zero_trust_core/zero_trust_core.dart';
import 'package:zerotrust_cast/app/cast.dart';
import 'package:zerotrust_cast/app/cast_config.dart';
import 'package:zerotrust_cast/l10n/l10n.dart';
import 'package:zerotrust_cast/ui/cast_home.dart';

/// Logical sizes: a Pixel 10 Pro upright, and the smallest phone still in
/// use.
const pixel = Size(412, 915);
const smallPhone = Size(320, 568);

const hebrew = Locale('he');

void window(WidgetTester tester, Size size) {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

/// Stands in for the Android side: records what the app asks of it and
/// lets a test send it statuses.
class FakeCastBridge implements CastBridge {
  final _statuses = StreamController<CastStatus>.broadcast();

  /// What start() answers, as if the consent screen got that answer.
  bool consent = true;
  final started = <(CastQuality, bool)>[];
  int stops = 0;
  int opens = 0;

  /// The TVs a search finds, the paired TV, and how pairing ends.
  List<FoundTv> tvs = const [];
  PairedTv? paired;
  PairingError? pairingFails;
  final pairedWith = <FoundTv>[];

  void send(CastStatus status) => _statuses.add(status);

  @override
  Future<bool> start(CastQuality quality, {bool sound = true}) async {
    started.add((quality, sound));
    return consent;
  }

  @override
  Future<void> stop() async => stops++;

  @override
  Stream<CastStatus> statuses() => _statuses.stream;

  @override
  Future<void> openOnTv() async => opens++;

  @override
  Future<PairedTv?> pairedTv() async => paired;

  @override
  Future<void> forgetTv() async => paired = null;

  @override
  Future<List<FoundTv>> findTvs() async => tvs;

  @override
  Future<PairedTv> pairTv(FoundTv tv, {void Function()? onPrompt}) async {
    pairedWith.add(tv);
    onPrompt?.call();
    final fails = pairingFails;
    if (fails != null) throw PairingException(fails);
    return paired = PairedTv(id: tv.id, name: tv.name);
  }
}

List<Override> testOverrides(FakeCastBridge bridge) => [
  ztAppConfigProvider.overrideWithValue(castAppConfig),
  ztPreferencesStoreProvider.overrideWithValue(InMemoryPreferencesStore()),
  accountServiceProvider.overrideWithValue(
    AccountService(const NoAccountBackend()),
  ),
  ztUpdatesProvider.overrideWithValue(null),
  castBridgeProvider.overrideWithValue(bridge),
];

Widget testApp(
  FakeCastBridge bridge, {
  Widget home = const CastHome(),
  Locale? locale,
}) => ProviderScope(
  overrides: testOverrides(bridge),
  child: MaterialApp(
    theme: ZtTheme.light(accent: castAccent),
    locale: locale,
    supportedLocales: ZtLanguages.supported,
    localizationsDelegates: const [AppL10n.delegate, ...ZtLanguages.delegates],
    home: home,
  ),
);

Finder key(String name) => find.byKey(Key(name));
