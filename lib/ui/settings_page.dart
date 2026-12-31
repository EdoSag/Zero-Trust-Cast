import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:zero_trust_core/zero_trust_core.dart';

import '../app_info.dart';
import '../l10n/l10n.dart';

/// The suite's settings screen. Cast has no account, so it shows what
/// needs none (language, theme, About) and Cast's own row.
class CastSettingsPage extends StatelessWidget {
  const CastSettingsPage({super.key});

  @override
  Widget build(BuildContext context) {
    final l = context.l10n;
    return ZtSettingsPage(
      accountOptional: true,
      version: appVersion,
      onSignedOut: () => Navigator.of(context).popUntil((r) => r.isFirst),
      // The browser opens these pages, not this app.
      onOpenUrl: (url) => launchUrl(url, mode: LaunchMode.externalApplication),
      privacyPolicyUrl: Uri.parse('https://zerotrust.bz/privacy'),
      termsUrl: Uri.parse('https://zerotrust.bz/terms'),
      supportUrl: Uri.parse('https://zerotrust.bz/support'),
      appSection: [
        ListTile(
          key: const Key('settings-home-network'),
          leading: const Icon(Icons.home_outlined),
          title: Text(l.homeNetworkOnly),
          subtitle: Text(l.homeNetworkOnlyHint),
        ),
      ],
    );
  }
}
