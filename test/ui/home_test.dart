import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:zerotrust_cast/app/cast.dart';

import '../support/app.dart';

const casting = CastStatus(
  state: CastState.casting,
  address: 'http://192.168.1.20:8080',
  width: 1920,
  height: 1080,
  fps: 30,
  kbps: 7800,
);

void main() {
  testWidgets('before casting the app offers Start and a quality', (
    tester,
  ) async {
    window(tester, pixel);
    await tester.pumpWidget(testApp(FakeCastBridge()));
    await tester.pump();
    expect(key('start'), findsOneWidget);
    expect(key('stop'), findsNothing);
    expect(key('quality'), findsOneWidget);
    expect(key('test-build-note'), findsOneWidget);
    expect(key('error'), findsNothing);
  });

  testWidgets('Start asks the phone with the quality picked', (tester) async {
    window(tester, pixel);
    final bridge = FakeCastBridge();
    await tester.pumpWidget(testApp(bridge));
    await tester.pump();
    await tester.tap(find.text('720p'));
    await tester.pump();
    await tester.tap(key('start'));
    await tester.pump();
    expect(bridge.started, [CastQuality.hd]);
    expect(key('error'), findsNothing);
  });

  testWidgets('turning down Android\'s consent screen says so', (tester) async {
    window(tester, pixel);
    final bridge = FakeCastBridge()..consent = false;
    await tester.pumpWidget(testApp(bridge));
    await tester.pump();
    await tester.tap(key('start'));
    await tester.pump();
    expect(key('error'), findsOneWidget);
    expect(key('start'), findsOneWidget);
  });

  testWidgets('while casting it shows the address to type on the TV', (
    tester,
  ) async {
    window(tester, pixel);
    final bridge = FakeCastBridge();
    await tester.pumpWidget(testApp(bridge));
    await tester.pump();
    bridge.send(casting);
    await tester.pump();
    expect(
      tester.widget<SelectableText>(key('address')).data,
      '192.168.1.20:8080',
    );
    expect(key('stop'), findsOneWidget);
    expect(key('start'), findsNothing);
    expect(key('delay'), findsNothing);

    bridge.send(
      const CastStatus(
        state: CastState.casting,
        address: 'http://192.168.1.20:8080',
        viewers: 1,
        tv: TvReport(delayMs: 85, dropped: 0, stalls: 0),
      ),
    );
    await tester.pump();
    await tester.pump();
    expect(key('delay'), findsOneWidget);
    expect(
      find.descendant(of: key('delay'), matching: find.textContaining('85')),
      findsOneWidget,
    );

    await tester.tap(key('stop'));
    await tester.pump();
    expect(bridge.stops, 1);
  });

  testWidgets('an error from the phone shows on the start screen', (
    tester,
  ) async {
    window(tester, pixel);
    final bridge = FakeCastBridge();
    await tester.pumpWidget(testApp(bridge));
    await tester.pump();
    bridge.send(const CastStatus(error: CastError.noWifi));
    await tester.pump();
    expect(key('error'), findsOneWidget);
  });

  testWidgets('in Hebrew the address still reads left to right', (
    tester,
  ) async {
    window(tester, pixel);
    final bridge = FakeCastBridge();
    await tester.pumpWidget(testApp(bridge, locale: hebrew));
    await tester.pump();
    bridge.send(casting);
    await tester.pump();
    expect(tester.takeException(), isNull);
    final direction = Directionality.of(tester.element(key('address')));
    expect(direction, TextDirection.ltr);
    expect(Directionality.of(tester.element(key('stop'))), TextDirection.rtl);
  });

  testWidgets('everything fits on the smallest phone', (tester) async {
    window(tester, smallPhone);
    final bridge = FakeCastBridge();
    await tester.pumpWidget(testApp(bridge));
    await tester.pump();
    expect(tester.takeException(), isNull);
    bridge.send(
      const CastStatus(
        state: CastState.casting,
        address: 'http://192.168.100.200:8089',
        viewers: 2,
        width: 1920,
        height: 1080,
        fps: 60,
        kbps: 12000,
        tv: TvReport(delayMs: 140, dropped: 12, stalls: 3),
      ),
    );
    await tester.pump();
    expect(tester.takeException(), isNull);
  });

  testWidgets('the settings page opens', (tester) async {
    window(tester, pixel);
    await tester.pumpWidget(testApp(FakeCastBridge()));
    await tester.pump();
    await tester.tap(key('open-settings'));
    await tester.pumpAndSettle();
    expect(key('settings-home-network'), findsOneWidget);
  });
}
