// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_l10n.dart';

// ignore_for_file: type=lint

/// The translations for Hebrew (`he`).
class AppL10nHe extends AppL10n {
  AppL10nHe([String locale = 'he']) : super(locale);

  @override
  String get appTitle => 'ZT Cast';

  @override
  String get settings => 'הגדרות';

  @override
  String get intro =>
      'הצגת מסך הטלפון בטלוויזיה. הטלפון והטלוויזיה צריכים להיות באותה רשת Wi-Fi.';

  @override
  String get testBuildNote =>
      'גרסת ניסיון: תמונה בלבד, בלי קול, והשידור עדיין לא מוצפן. מומלץ להשתמש בה ברשת ה-Wi-Fi של הבית.';

  @override
  String get quality => 'תמונה';

  @override
  String get qualityHd => '720p';

  @override
  String get qualityFullHd => '1080p';

  @override
  String get qualityFullHdSmooth => '1080p 60';

  @override
  String get qualityHint =>
      'הגדרות גבוהות דורשות Wi-Fi חזק יותר. אם התמונה בטלוויזיה מקרטעת, כדאי לבחור 720p.';

  @override
  String get start => 'התחלת שידור';

  @override
  String get starting => 'מתחיל…';

  @override
  String get stop => 'עצירת השידור';

  @override
  String get openOnTv => 'בטלוויזיה, פותחים את הדפדפן ונכנסים לכתובת:';

  @override
  String get copyAddress => 'העתקת הכתובת';

  @override
  String get addressCopied => 'הכתובת הועתקה';

  @override
  String get waitingForTv => 'ממתין שהטלוויזיה תתחבר.';

  @override
  String tvConnected(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'מוצג ב-$count טלוויזיות',
      one: 'מוצג בטלוויזיה אחת',
    );
    return '$_temp0';
  }

  @override
  String get statPicture => 'תמונה';

  @override
  String statPictureValue(int width, int height, int fps) {
    return '$width×$height, $fps בשנייה';
  }

  @override
  String get statData => 'קצב שליחה';

  @override
  String statDataValue(String mbps) {
    return '$mbps מגה-ביט לשנייה';
  }

  @override
  String get statDelay => 'השהיה בטלוויזיה';

  @override
  String statDelayValue(int ms) {
    return '$ms אלפיות שנייה';
  }

  @override
  String get statMeasuring => 'מודד…';

  @override
  String get statSmoothness => 'דילוגים בטלוויזיה';

  @override
  String statSmoothnessValue(int dropped, int stalls) {
    return '$dropped תמונות, $stalls עצירות';
  }

  @override
  String get errorConsent => 'כדי לשדר, Android צריך לאשר הקלטה של המסך.';

  @override
  String get errorNoWifi => 'קודם צריך לחבר את הטלפון ל-Wi-Fi.';

  @override
  String get errorPort =>
      'הטלפון לא הצליח לפתוח חיבור לטלוויזיה. כדאי לנסות שוב.';

  @override
  String get errorEncoder =>
      'שבב הווידאו של הטלפון נעצר. כדאי לנסות שוב, או לבחור 720p.';

  @override
  String get errorOther => 'השידור נעצר. כדאי לנסות שוב.';

  @override
  String get homeNetworkOnly => 'רק ברשת הביתית';

  @override
  String get homeNetworkOnlyHint =>
      'התמונה עוברת ישירות מהטלפון לטלוויזיה דרך ה-Wi-Fi שלך. בלי ענן, בלי חשבון, והאפליקציה לא מתחברת לאינטרנט.';
}
