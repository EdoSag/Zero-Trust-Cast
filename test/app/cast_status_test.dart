import 'package:flutter_test/flutter_test.dart';
import 'package:zerotrust_cast/app/cast.dart';

void main() {
  test('a status from the phone reads in full', () {
    final status = CastStatus.fromMap({
      'state': 'casting',
      'address': 'http://192.168.1.20:8080',
      'viewers': 1,
      'width': 1920,
      'height': 1080,
      'fps': 30,
      'kbps': 7800,
      'tv': {
        'delay': 84.6,
        'buffer': 110,
        'dropped': 2,
        'stalls': 0,
        'ua': 'Mozilla/5.0 (Web0S; Linux/SmartTV)',
      },
    });
    expect(status.state, CastState.casting);
    expect(status.error, isNull);
    expect(status.address, 'http://192.168.1.20:8080');
    expect(status.viewers, 1);
    expect((status.width, status.height, status.fps), (1920, 1080, 30));
    expect(status.kbps, 7800);
    expect(status.tv!.delayMs, 85);
    expect(status.tv!.bufferMs, 110);
    expect(status.tv!.browser, contains('Web0S'));
  });

  test('errors read as their kind, and unknown ones as other', () {
    CastError? error(String code) =>
        CastStatus.fromMap({'state': 'idle', 'error': code}).error;
    expect(error('consent'), CastError.consent);
    expect(error('no_wifi'), CastError.noWifi);
    expect(error('port'), CastError.port);
    expect(error('encoder'), CastError.encoder);
    expect(error('something new'), CastError.other);
  });

  test('missing or odd values fall back to an idle cast', () {
    final status = CastStatus.fromMap({'viewers': 'two', 'tv': 'none'});
    expect(status.state, CastState.idle);
    expect(status.viewers, 0);
    expect(status.address, '');
    expect(status.width, isNull);
    expect(status.tv, isNull);
  });

  test('a TV report without a delay yet says so', () {
    final tv = TvReport.fromMap({'delay': null, 'buffer': double.nan});
    expect(tv.delayMs, isNull);
    expect(tv.bufferMs, isNull);
  });

  test('every quality fits a TV frame and stays within home Wi-Fi', () {
    for (final q in CastQuality.values) {
      expect(q.longSide, lessThanOrEqualTo(1920));
      expect(q.fps, anyOf(30, 60));
      expect(q.bitrate, lessThanOrEqualTo(12000000));
    }
  });

  test('sound and the paired TV read from the status', () {
    final status = CastStatus.fromMap({
      'state': 'casting',
      'sound': 'unavailable',
      'tvLink': 'changed',
      'tvName': 'Bedroom TV',
      'tv': {'sound': 'press OK'},
    });
    expect(status.sound, CastSound.unavailable);
    expect(status.tvLink, TvLinkState.changed);
    expect(status.tvName, 'Bedroom TV');
    expect(status.tv!.soundNeedsOk, isTrue);
    expect(CastStatus.fromMap({'tvLink': 'other'}).tvLink, isNull);
    expect(CastStatus.fromMap({}).sound, CastSound.off);
  });
}
