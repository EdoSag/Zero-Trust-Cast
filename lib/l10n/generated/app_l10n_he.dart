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
      'גרסת ניסיון: השידור עדיין לא מוצפן. מומלץ להשתמש בה ברשת ה-Wi-Fi של הבית.';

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
      'התמונה והקול עוברים ישירות מהטלפון לטלוויזיה דרך ה-Wi-Fi שלך. בלי ענן, בלי חשבון, והאפליקציה מתחברת רק לטלוויזיה שלך.';

  @override
  String get sound => 'קול';

  @override
  String get soundHint =>
      'שולח לטלוויזיה את מה שהטלפון משמיע. Android קורא לזה הקלטת אודיו; המיקרופון נשאר כבוי. יש אפליקציות שלא מאפשרות את זה, ואז אין מהן קול.';

  @override
  String get soundUnavailable =>
      'אין קול: ההרשאה של Android להקלטת אודיו לא אושרה.';

  @override
  String get soundNeedsOk => 'כדי להפעיל את הקול, לוחצים OK בשלט של הטלוויזיה.';

  @override
  String get statSound => 'קול';

  @override
  String get statSoundOn => 'פועל';

  @override
  String get statSoundOff => 'כבוי';

  @override
  String get tvTitle => 'הטלוויזיה שלך';

  @override
  String get tvNotPaired =>
      'מצמידים את טלוויזיית ה-LG פעם אחת, והשידור נפתח בה מעצמו.';

  @override
  String tvPaired(String name) {
    return 'השידור נפתח מעצמו ב-$name.';
  }

  @override
  String get pairTv => 'הצמדה לטלוויזיה';

  @override
  String get forgetTv => 'שכחת הטלוויזיה';

  @override
  String get pairTitle => 'הצמדה לטלוויזיה';

  @override
  String get pairIntro =>
      'מדליקים את הטלוויזיה ומוודאים שהיא באותה רשת Wi-Fi כמו הטלפון.';

  @override
  String get pairSearching => 'מחפש טלוויזיות LG…';

  @override
  String get pairNoneFound =>
      'לא נמצאה טלוויזיית LG ברשת הזו. כדאי לבדוק שהטלוויזיה דולקת, או להקליד את הכתובת שלה.';

  @override
  String get pairSearchAgain => 'חיפוש חוזר';

  @override
  String get pairByAddress => 'או להקליד את הכתובת של הטלוויזיה';

  @override
  String get pairAddressHint => 'למשל 192.168.1.30, מהגדרות הרשת של הטלוויזיה';

  @override
  String get pairAddressButton => 'הצמדה';

  @override
  String pairWaiting(String name) {
    return 'מתחבר ל-$name…';
  }

  @override
  String get pairAccept =>
      'בטלוויזיה, בוחרים Accept כדי לאפשר ל-ZT Cast לפתוח את הדף שלו.';

  @override
  String pairDone(String name) {
    return 'הוצמד ל-$name.';
  }

  @override
  String get pairRefused =>
      'הטלוויזיה לא אישרה. כדאי לנסות שוב ולבחור Accept בטלוויזיה.';

  @override
  String get pairTimeout =>
      'אף אחד לא ענה בטלוויזיה. כדאי לנסות שוב ולבחור Accept בטלוויזיה.';

  @override
  String get pairNetwork =>
      'הטלפון לא הצליח להגיע לטלוויזיה. כדאי לבדוק שהיא דולקת ובאותה רשת Wi-Fi.';

  @override
  String get pairAddress => 'זו לא כתובת ברשת ביתית.';

  @override
  String tvOpening(String name) {
    return 'נפתח ב-$name…';
  }

  @override
  String tvOpened(String name) {
    return 'נפתח ב-$name.';
  }

  @override
  String tvFailed(String name) {
    return 'לא הצלחתי להגיע ל-$name. היא דולקת?';
  }

  @override
  String tvChanged(String name) {
    return '$name היא לא הטלוויזיה שהוצמדה. צריך להצמיד אותה שוב.';
  }

  @override
  String tvRefused(String name) {
    return '$name דחתה את הטלפון. צריך להצמיד שוב.';
  }

  @override
  String get tvOpenAgain => 'פתיחה חוזרת בטלוויזיה';

  @override
  String get orOpenOnTv => 'או, בכל טלוויזיה, פותחים את הדפדפן ונכנסים לכתובת:';
}
