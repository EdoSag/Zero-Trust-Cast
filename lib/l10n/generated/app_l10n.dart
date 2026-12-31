import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_l10n_en.dart';
import 'app_l10n_he.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppL10n
/// returned by `AppL10n.of(context)`.
///
/// Applications need to include `AppL10n.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'generated/app_l10n.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppL10n.localizationsDelegates,
///   supportedLocales: AppL10n.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppL10n.supportedLocales
/// property.
abstract class AppL10n {
  AppL10n(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppL10n of(BuildContext context) {
    return Localizations.of<AppL10n>(context, AppL10n)!;
  }

  static const LocalizationsDelegate<AppL10n> delegate = _AppL10nDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('en'),
    Locale('he'),
  ];

  /// No description provided for @appTitle.
  ///
  /// In en, this message translates to:
  /// **'ZT Cast'**
  String get appTitle;

  /// No description provided for @settings.
  ///
  /// In en, this message translates to:
  /// **'Settings'**
  String get settings;

  /// No description provided for @intro.
  ///
  /// In en, this message translates to:
  /// **'Show your phone\'s screen on your TV. The phone and the TV need to be on the same Wi-Fi.'**
  String get intro;

  /// No description provided for @testBuildNote.
  ///
  /// In en, this message translates to:
  /// **'Test build: the stream is not encrypted yet. Use it on your own home Wi-Fi.'**
  String get testBuildNote;

  /// No description provided for @quality.
  ///
  /// In en, this message translates to:
  /// **'Picture'**
  String get quality;

  /// No description provided for @qualityHd.
  ///
  /// In en, this message translates to:
  /// **'720p'**
  String get qualityHd;

  /// No description provided for @qualityFullHd.
  ///
  /// In en, this message translates to:
  /// **'1080p'**
  String get qualityFullHd;

  /// No description provided for @qualityFullHdSmooth.
  ///
  /// In en, this message translates to:
  /// **'1080p 60'**
  String get qualityFullHdSmooth;

  /// No description provided for @qualityHint.
  ///
  /// In en, this message translates to:
  /// **'Higher settings need a stronger Wi-Fi. If the TV stutters, pick 720p.'**
  String get qualityHint;

  /// No description provided for @start.
  ///
  /// In en, this message translates to:
  /// **'Start casting'**
  String get start;

  /// No description provided for @starting.
  ///
  /// In en, this message translates to:
  /// **'Starting…'**
  String get starting;

  /// No description provided for @stop.
  ///
  /// In en, this message translates to:
  /// **'Stop casting'**
  String get stop;

  /// No description provided for @openOnTv.
  ///
  /// In en, this message translates to:
  /// **'On the TV, open the web browser and go to:'**
  String get openOnTv;

  /// No description provided for @copyAddress.
  ///
  /// In en, this message translates to:
  /// **'Copy the address'**
  String get copyAddress;

  /// No description provided for @addressCopied.
  ///
  /// In en, this message translates to:
  /// **'Address copied'**
  String get addressCopied;

  /// No description provided for @waitingForTv.
  ///
  /// In en, this message translates to:
  /// **'Waiting for the TV to connect.'**
  String get waitingForTv;

  /// No description provided for @tvConnected.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Showing on 1 TV} other{Showing on {count} TVs}}'**
  String tvConnected(int count);

  /// No description provided for @statPicture.
  ///
  /// In en, this message translates to:
  /// **'Picture'**
  String get statPicture;

  /// No description provided for @statPictureValue.
  ///
  /// In en, this message translates to:
  /// **'{width}×{height}, {fps} per second'**
  String statPictureValue(int width, int height, int fps);

  /// No description provided for @statData.
  ///
  /// In en, this message translates to:
  /// **'Sending'**
  String get statData;

  /// No description provided for @statDataValue.
  ///
  /// In en, this message translates to:
  /// **'{mbps} Mbit/s'**
  String statDataValue(String mbps);

  /// No description provided for @statDelay.
  ///
  /// In en, this message translates to:
  /// **'Delay on the TV'**
  String get statDelay;

  /// No description provided for @statDelayValue.
  ///
  /// In en, this message translates to:
  /// **'{ms} ms'**
  String statDelayValue(int ms);

  /// No description provided for @statMeasuring.
  ///
  /// In en, this message translates to:
  /// **'Measuring…'**
  String get statMeasuring;

  /// No description provided for @statSmoothness.
  ///
  /// In en, this message translates to:
  /// **'Skipped on the TV'**
  String get statSmoothness;

  /// No description provided for @statSmoothnessValue.
  ///
  /// In en, this message translates to:
  /// **'{dropped} pictures, {stalls} pauses'**
  String statSmoothnessValue(int dropped, int stalls);

  /// No description provided for @errorConsent.
  ///
  /// In en, this message translates to:
  /// **'Casting needs Android\'s permission to record the screen.'**
  String get errorConsent;

  /// No description provided for @errorNoWifi.
  ///
  /// In en, this message translates to:
  /// **'Connect the phone to your Wi-Fi first.'**
  String get errorNoWifi;

  /// No description provided for @errorPort.
  ///
  /// In en, this message translates to:
  /// **'The phone could not open a connection for the TV. Try again.'**
  String get errorPort;

  /// No description provided for @errorEncoder.
  ///
  /// In en, this message translates to:
  /// **'The phone\'s video chip stopped. Try again, or pick 720p.'**
  String get errorEncoder;

  /// No description provided for @errorOther.
  ///
  /// In en, this message translates to:
  /// **'Casting stopped. Try again.'**
  String get errorOther;

  /// No description provided for @homeNetworkOnly.
  ///
  /// In en, this message translates to:
  /// **'Home network only'**
  String get homeNetworkOnly;

  /// No description provided for @homeNetworkOnlyHint.
  ///
  /// In en, this message translates to:
  /// **'The picture and sound go straight from this phone to your TV over your Wi-Fi. No cloud, no account, and the app connects to nothing but your TV.'**
  String get homeNetworkOnlyHint;

  /// No description provided for @sound.
  ///
  /// In en, this message translates to:
  /// **'Sound'**
  String get sound;

  /// No description provided for @soundHint.
  ///
  /// In en, this message translates to:
  /// **'Sends what the phone plays to the TV. Android calls this recording audio; the microphone stays off. Some apps don\'t allow it and stay silent.'**
  String get soundHint;

  /// No description provided for @soundUnavailable.
  ///
  /// In en, this message translates to:
  /// **'No sound: Android\'s permission to record audio was turned down.'**
  String get soundUnavailable;

  /// No description provided for @soundNeedsOk.
  ///
  /// In en, this message translates to:
  /// **'Press OK on the TV remote to turn on the sound.'**
  String get soundNeedsOk;

  /// No description provided for @statSound.
  ///
  /// In en, this message translates to:
  /// **'Sound'**
  String get statSound;

  /// No description provided for @statSoundOn.
  ///
  /// In en, this message translates to:
  /// **'On'**
  String get statSoundOn;

  /// No description provided for @statSoundOff.
  ///
  /// In en, this message translates to:
  /// **'Off'**
  String get statSoundOff;

  /// No description provided for @tvTitle.
  ///
  /// In en, this message translates to:
  /// **'Your TV'**
  String get tvTitle;

  /// No description provided for @tvNotPaired.
  ///
  /// In en, this message translates to:
  /// **'Pair your LG TV once, and casting opens on it by itself.'**
  String get tvNotPaired;

  /// No description provided for @tvPaired.
  ///
  /// In en, this message translates to:
  /// **'Casting opens on {name} by itself.'**
  String tvPaired(String name);

  /// No description provided for @pairTv.
  ///
  /// In en, this message translates to:
  /// **'Pair with your TV'**
  String get pairTv;

  /// No description provided for @forgetTv.
  ///
  /// In en, this message translates to:
  /// **'Forget this TV'**
  String get forgetTv;

  /// No description provided for @pairTitle.
  ///
  /// In en, this message translates to:
  /// **'Pair with your TV'**
  String get pairTitle;

  /// No description provided for @pairIntro.
  ///
  /// In en, this message translates to:
  /// **'Turn on the TV and keep it on the same Wi-Fi as the phone.'**
  String get pairIntro;

  /// No description provided for @pairSearching.
  ///
  /// In en, this message translates to:
  /// **'Looking for LG TVs…'**
  String get pairSearching;

  /// No description provided for @pairNoneFound.
  ///
  /// In en, this message translates to:
  /// **'No LG TV found on this Wi-Fi. Check that the TV is on, or type its address.'**
  String get pairNoneFound;

  /// No description provided for @pairSearchAgain.
  ///
  /// In en, this message translates to:
  /// **'Search again'**
  String get pairSearchAgain;

  /// No description provided for @pairByAddress.
  ///
  /// In en, this message translates to:
  /// **'Or type the TV\'s address'**
  String get pairByAddress;

  /// No description provided for @pairAddressHint.
  ///
  /// In en, this message translates to:
  /// **'Like 192.168.1.30, from the TV\'s network settings'**
  String get pairAddressHint;

  /// No description provided for @pairAddressButton.
  ///
  /// In en, this message translates to:
  /// **'Pair'**
  String get pairAddressButton;

  /// No description provided for @pairWaiting.
  ///
  /// In en, this message translates to:
  /// **'Connecting to {name}…'**
  String pairWaiting(String name);

  /// No description provided for @pairAccept.
  ///
  /// In en, this message translates to:
  /// **'On the TV, choose Accept to let ZT Cast open its page.'**
  String get pairAccept;

  /// No description provided for @pairDone.
  ///
  /// In en, this message translates to:
  /// **'Paired with {name}.'**
  String pairDone(String name);

  /// No description provided for @pairRefused.
  ///
  /// In en, this message translates to:
  /// **'The TV did not allow it. Try again and choose Accept on the TV.'**
  String get pairRefused;

  /// No description provided for @pairTimeout.
  ///
  /// In en, this message translates to:
  /// **'Nobody answered on the TV. Try again and choose Accept on the TV.'**
  String get pairTimeout;

  /// No description provided for @pairNetwork.
  ///
  /// In en, this message translates to:
  /// **'The phone could not reach the TV. Check that it is on and on the same Wi-Fi.'**
  String get pairNetwork;

  /// No description provided for @pairAddress.
  ///
  /// In en, this message translates to:
  /// **'That is not an address on a home network.'**
  String get pairAddress;

  /// No description provided for @tvOpening.
  ///
  /// In en, this message translates to:
  /// **'Opening on {name}…'**
  String tvOpening(String name);

  /// No description provided for @tvOpened.
  ///
  /// In en, this message translates to:
  /// **'Opened on {name}.'**
  String tvOpened(String name);

  /// No description provided for @tvFailed.
  ///
  /// In en, this message translates to:
  /// **'Could not reach {name}. Is it on?'**
  String tvFailed(String name);

  /// No description provided for @tvChanged.
  ///
  /// In en, this message translates to:
  /// **'{name} is not the TV you paired. Pair it again to use it.'**
  String tvChanged(String name);

  /// No description provided for @tvRefused.
  ///
  /// In en, this message translates to:
  /// **'{name} turned the phone away. Pair it again.'**
  String tvRefused(String name);

  /// No description provided for @tvOpenAgain.
  ///
  /// In en, this message translates to:
  /// **'Open on the TV again'**
  String get tvOpenAgain;

  /// No description provided for @orOpenOnTv.
  ///
  /// In en, this message translates to:
  /// **'Or, on any TV, open the web browser and go to:'**
  String get orOpenOnTv;
}

class _AppL10nDelegate extends LocalizationsDelegate<AppL10n> {
  const _AppL10nDelegate();

  @override
  Future<AppL10n> load(Locale locale) {
    return SynchronousFuture<AppL10n>(lookupAppL10n(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en', 'he'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppL10nDelegate old) => false;
}

AppL10n lookupAppL10n(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppL10nEn();
    case 'he':
      return AppL10nHe();
  }

  throw FlutterError(
    'AppL10n.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
