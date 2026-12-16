// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_l10n.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppL10nEn extends AppL10n {
  AppL10nEn([String locale = 'en']) : super(locale);

  @override
  String get appTitle => 'ZT Cast';

  @override
  String get settings => 'Settings';

  @override
  String get intro =>
      'Show your phone\'s screen on your TV. The phone and the TV need to be on the same Wi-Fi.';

  @override
  String get testBuildNote =>
      'Test build: picture only, no sound, and the stream is not encrypted yet. Use it on your own home Wi-Fi.';

  @override
  String get quality => 'Picture';

  @override
  String get qualityHd => '720p';

  @override
  String get qualityFullHd => '1080p';

  @override
  String get qualityFullHdSmooth => '1080p 60';

  @override
  String get qualityHint =>
      'Higher settings need a stronger Wi-Fi. If the TV stutters, pick 720p.';

  @override
  String get start => 'Start casting';

  @override
  String get starting => 'Starting…';

  @override
  String get stop => 'Stop casting';

  @override
  String get openOnTv => 'On the TV, open the web browser and go to:';

  @override
  String get copyAddress => 'Copy the address';

  @override
  String get addressCopied => 'Address copied';

  @override
  String get waitingForTv => 'Waiting for the TV to connect.';

  @override
  String tvConnected(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Showing on $count TVs',
      one: 'Showing on 1 TV',
    );
    return '$_temp0';
  }

  @override
  String get statPicture => 'Picture';

  @override
  String statPictureValue(int width, int height, int fps) {
    return '$width×$height, $fps per second';
  }

  @override
  String get statData => 'Sending';

  @override
  String statDataValue(String mbps) {
    return '$mbps Mbit/s';
  }

  @override
  String get statDelay => 'Delay on the TV';

  @override
  String statDelayValue(int ms) {
    return '$ms ms';
  }

  @override
  String get statMeasuring => 'Measuring…';

  @override
  String get statSmoothness => 'Skipped on the TV';

  @override
  String statSmoothnessValue(int dropped, int stalls) {
    return '$dropped pictures, $stalls pauses';
  }

  @override
  String get errorConsent =>
      'Casting needs Android\'s permission to record the screen.';

  @override
  String get errorNoWifi => 'Connect the phone to your Wi-Fi first.';

  @override
  String get errorPort =>
      'The phone could not open a connection for the TV. Try again.';

  @override
  String get errorEncoder =>
      'The phone\'s video chip stopped. Try again, or pick 720p.';

  @override
  String get errorOther => 'Casting stopped. Try again.';

  @override
  String get homeNetworkOnly => 'Home network only';

  @override
  String get homeNetworkOnlyHint =>
      'The picture goes straight from this phone to the TV over your Wi-Fi. No cloud, no account, and the app never connects to the internet.';
}
