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
      'Test build: the stream is not encrypted yet. Use it on your own home Wi-Fi.';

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
      'The picture and sound go straight from this phone to your TV over your Wi-Fi. No cloud, no account, and the app connects to nothing but your TV.';

  @override
  String get sound => 'Sound';

  @override
  String get soundHint =>
      'Sends what the phone plays to the TV. Android calls this recording audio; the microphone stays off. Some apps don\'t allow it and stay silent.';

  @override
  String get soundUnavailable =>
      'No sound: Android\'s permission to record audio was turned down.';

  @override
  String get soundNeedsOk => 'Press OK on the TV remote to turn on the sound.';

  @override
  String get statSound => 'Sound';

  @override
  String get statSoundOn => 'On';

  @override
  String get statSoundOff => 'Off';

  @override
  String get tvTitle => 'Your TV';

  @override
  String get tvNotPaired =>
      'Pair your LG TV once, and casting opens on it by itself.';

  @override
  String tvPaired(String name) {
    return 'Casting opens on $name by itself.';
  }

  @override
  String get pairTv => 'Pair with your TV';

  @override
  String get forgetTv => 'Forget this TV';

  @override
  String get pairTitle => 'Pair with your TV';

  @override
  String get pairIntro =>
      'Turn on the TV and keep it on the same Wi-Fi as the phone.';

  @override
  String get pairSearching => 'Looking for LG TVs…';

  @override
  String get pairNoneFound =>
      'No LG TV found on this Wi-Fi. Check that the TV is on, or type its address.';

  @override
  String get pairSearchAgain => 'Search again';

  @override
  String get pairByAddress => 'Or type the TV\'s address';

  @override
  String get pairAddressHint =>
      'Like 192.168.1.30, from the TV\'s network settings';

  @override
  String get pairAddressButton => 'Pair';

  @override
  String pairWaiting(String name) {
    return 'Connecting to $name…';
  }

  @override
  String get pairAccept =>
      'On the TV, choose Accept to let ZT Cast open its page.';

  @override
  String pairDone(String name) {
    return 'Paired with $name.';
  }

  @override
  String get pairRefused =>
      'The TV did not allow it. Try again and choose Accept on the TV.';

  @override
  String get pairTimeout =>
      'Nobody answered on the TV. Try again and choose Accept on the TV.';

  @override
  String get pairNetwork =>
      'The phone could not reach the TV. Check that it is on and on the same Wi-Fi.';

  @override
  String get pairAddress => 'That is not an address on a home network.';

  @override
  String tvOpening(String name) {
    return 'Opening on $name…';
  }

  @override
  String tvOpened(String name) {
    return 'Opened on $name.';
  }

  @override
  String tvFailed(String name) {
    return 'Could not reach $name. Is it on?';
  }

  @override
  String tvChanged(String name) {
    return '$name is not the TV you paired. Pair it again to use it.';
  }

  @override
  String tvRefused(String name) {
    return '$name turned the phone away. Pair it again.';
  }

  @override
  String get tvOpenAgain => 'Open on the TV again';

  @override
  String get orOpenOnTv => 'Or, on any TV, open the web browser and go to:';
}
