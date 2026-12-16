import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:zero_trust_core/zero_trust_core.dart';

import 'app/cast_config.dart';
import 'l10n/l10n.dart';
import 'ui/cast_home.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  // English or Hebrew, as picked in Settings, from the first frame.
  await ZtLanguageController.preload();
  runApp(
    ProviderScope(
      overrides: [
        ztAppConfigProvider.overrideWithValue(castAppConfig),
        // No account and no server: the picture goes from the phone to the
        // TV on the home network.
        accountServiceProvider.overrideWithValue(
          AccountService(const NoAccountBackend()),
        ),
        // The app never connects to the internet, so it does not look for
        // updates itself.
        ztUpdatesProvider.overrideWithValue(null),
      ],
      child: const ZeroTrustCastApp(),
    ),
  );
}

class ZeroTrustCastApp extends ConsumerWidget {
  const ZeroTrustCastApp({super.key, this.home = const CastHome()});

  final Widget home;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return ZtThemeBuilder(
      builder: (context, theme, darkTheme, mode) => MaterialApp(
        // On-device task switcher label; the store name is Zero-Trust Cast.
        title: 'ZT Cast',
        debugShowCheckedModeBanner: false,
        theme: theme,
        darkTheme: darkTheme,
        themeMode: mode,
        locale: ref.watch(ztLanguageProvider),
        supportedLocales: ZtLanguages.supported,
        localizationsDelegates: const [
          AppL10n.delegate,
          ...ZtLanguages.delegates,
        ],
        home: home,
      ),
    );
  }
}
