import 'package:flutter/widgets.dart';

import '../app/cast.dart';
import 'generated/app_l10n.dart';

export 'generated/app_l10n.dart';

extension AppL10nContext on BuildContext {
  /// The app's texts in the current language.
  AppL10n get l10n => AppL10n.of(this);
}

extension CastErrorText on AppL10n {
  /// Why the cast did not start or stopped, in words.
  String error(CastError error) => switch (error) {
    CastError.consent => errorConsent,
    CastError.noWifi => errorNoWifi,
    CastError.port => errorPort,
    CastError.encoder => errorEncoder,
    CastError.other => errorOther,
  };

  String qualityName(CastQuality quality) => switch (quality) {
    CastQuality.hd => qualityHd,
    CastQuality.fullHd => qualityFullHd,
    CastQuality.fullHdSmooth => qualityFullHdSmooth,
  };
}
