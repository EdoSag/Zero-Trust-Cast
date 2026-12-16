import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// How sharp and how smooth the picture on the TV is. More of either
/// needs a stronger Wi-Fi.
enum CastQuality {
  hd(longSide: 1280, fps: 30, bitrate: 4000000),
  fullHd(longSide: 1920, fps: 30, bitrate: 8000000),
  fullHdSmooth(longSide: 1920, fps: 60, bitrate: 12000000);

  const CastQuality({
    required this.longSide,
    required this.fps,
    required this.bitrate,
  });

  /// The picture's width on a TV's 16:9 frame, in pixels.
  final int longSide;
  final int fps;

  /// Bits per second the phone aims for.
  final int bitrate;
}

enum CastState { idle, starting, casting }

/// Why a cast did not start or stopped on its own.
enum CastError {
  /// Android's consent screen was turned down.
  consent,

  /// The phone is not on a Wi-Fi network (or a cable).
  noWifi,

  /// No free port for the TV to connect to.
  port,

  /// The phone's video chip refused or stopped.
  encoder,

  /// Anything else.
  other,
}

/// What the TV's page reports about itself, once a second.
class TvReport {
  const TvReport({
    this.delayMs,
    this.bufferMs,
    this.dropped,
    this.stalls,
    this.browser,
  });

  factory TvReport.fromMap(Map<Object?, Object?> map) => TvReport(
    delayMs: _int(map['delay']),
    bufferMs: _int(map['buffer']),
    dropped: _int(map['dropped']),
    stalls: _int(map['stalls']),
    browser: map['ua'] is String ? map['ua'] as String : null,
  );

  /// From the moment a picture is drawn on the phone to the moment it is
  /// on the TV, as the TV's page works it out. Null until it has measured.
  final int? delayMs;

  /// How much picture waits on the TV, in milliseconds.
  final int? bufferMs;
  final int? dropped;
  final int? stalls;
  final String? browser;
}

/// The cast as the phone sees it.
class CastStatus {
  const CastStatus({
    this.state = CastState.idle,
    this.error,
    this.address = '',
    this.viewers = 0,
    this.width,
    this.height,
    this.fps = 0,
    this.kbps = 0,
    this.tv,
  });

  factory CastStatus.fromMap(Map<Object?, Object?> map) {
    final tv = map['tv'];
    return CastStatus(
      state: switch (map['state']) {
        'starting' => CastState.starting,
        'casting' => CastState.casting,
        _ => CastState.idle,
      },
      error: switch (map['error']) {
        null => null,
        'consent' => CastError.consent,
        'no_wifi' => CastError.noWifi,
        'port' => CastError.port,
        'encoder' => CastError.encoder,
        _ => CastError.other,
      },
      address: map['address'] is String ? map['address'] as String : '',
      viewers: _int(map['viewers']) ?? 0,
      width: _int(map['width']),
      height: _int(map['height']),
      fps: _int(map['fps']) ?? 0,
      kbps: _int(map['kbps']) ?? 0,
      tv: tv is Map ? TvReport.fromMap(tv) : null,
    );
  }

  final CastState state;
  final CastError? error;

  /// What to open in the TV's browser, like http://192.168.1.20:8080.
  final String address;

  /// TVs showing the picture now.
  final int viewers;
  final int? width;
  final int? height;

  /// Pictures sent in the last second.
  final int fps;

  /// Kilobits sent in the last second.
  final int kbps;
  final TvReport? tv;
}

int? _int(Object? value) => switch (value) {
  final int v => v,
  final double v when v.isFinite => v.round(),
  _ => null,
};

/// The bridge to the Android side (MainActivity and CastService).
class CastBridge {
  const CastBridge();

  static const _methods = MethodChannel('dev.sagron.zerotrustcast/cast');
  static const _status = EventChannel('dev.sagron.zerotrustcast/status');

  /// Shows Android's consent screen and, on yes, starts casting. False
  /// when the consent was turned down.
  Future<bool> start(CastQuality quality) async {
    final started = await _methods.invokeMethod<bool>('start', {
      'longSide': quality.longSide,
      'fps': quality.fps,
      'bitrate': quality.bitrate,
    });
    return started ?? false;
  }

  Future<void> stop() => _methods.invokeMethod<void>('stop');

  Stream<CastStatus> statuses() => _status.receiveBroadcastStream().map(
    (event) => event is Map ? CastStatus.fromMap(event) : const CastStatus(),
  );
}

final castBridgeProvider = Provider<CastBridge>((ref) => const CastBridge());

final castStatusProvider = StreamProvider<CastStatus>(
  (ref) => ref.watch(castBridgeProvider).statuses(),
);

/// The picture quality picked on the home screen. Kept until the app
/// closes; the test build has no stored settings.
class CastQualityChoice extends Notifier<CastQuality> {
  @override
  CastQuality build() => CastQuality.fullHd;

  void set(CastQuality quality) => state = quality;
}

final castQualityProvider = NotifierProvider<CastQualityChoice, CastQuality>(
  CastQualityChoice.new,
);
