import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../app/cast.dart';
import '../l10n/l10n.dart';
import 'pair_tv_page.dart';
import 'settings_page.dart';

/// The app's one screen: start, the address to open on the TV, how the
/// stream is doing, and stop.
class CastHome extends ConsumerStatefulWidget {
  const CastHome({super.key});

  @override
  ConsumerState<CastHome> createState() => _CastHomeState();
}

class _CastHomeState extends ConsumerState<CastHome> {
  /// True from the tap on Start until Android's consent screen is answered.
  bool _asking = false;

  /// Shown when the consent screen was turned down.
  CastError? _refused;

  Future<void> _start() async {
    setState(() {
      _asking = true;
      _refused = null;
    });
    var started = false;
    try {
      started = await ref
          .read(castBridgeProvider)
          .start(
            ref.read(castQualityProvider),
            sound: ref.read(castSoundProvider),
          );
    } on PlatformException {
      started = false;
    }
    if (!mounted) return;
    setState(() {
      _asking = false;
      if (!started) _refused = CastError.consent;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l = context.l10n;
    final status =
        ref.watch(castStatusProvider).asData?.value ?? const CastStatus();
    final error = _refused ?? status.error;
    final busy = _asking || status.state == CastState.starting;
    return Scaffold(
      appBar: AppBar(
        title: Text(l.appTitle),
        actions: [
          IconButton(
            key: const Key('open-settings'),
            tooltip: l.settings,
            icon: const Icon(Icons.settings_outlined),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const CastSettingsPage()),
            ),
          ),
        ],
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (status.state == CastState.casting)
                _Casting(status: status)
              else
                _Ready(error: error, busy: busy),
              const SizedBox(height: 24),
              if (status.state == CastState.casting)
                FilledButton.icon(
                  key: const Key('stop'),
                  onPressed: () => ref.read(castBridgeProvider).stop(),
                  icon: const Icon(Icons.stop_circle_outlined),
                  label: Text(l.stop),
                )
              else
                FilledButton.icon(
                  key: const Key('start'),
                  onPressed: busy ? null : _start,
                  icon: busy
                      ? const SizedBox.square(
                          dimension: 18,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : const Icon(Icons.cast),
                  label: Text(busy ? l.starting : l.start),
                ),
              const SizedBox(height: 24),
              Text(
                l.testBuildNote,
                key: const Key('test-build-note'),
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Ready extends ConsumerWidget {
  const _Ready({required this.error, required this.busy});

  final CastError? error;
  final bool busy;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l = context.l10n;
    final theme = Theme.of(context);
    final quality = ref.watch(castQualityProvider);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: 16),
        Icon(Icons.connected_tv, size: 72, color: theme.colorScheme.primary),
        const SizedBox(height: 16),
        Text(l.intro, style: theme.textTheme.bodyLarge),
        const SizedBox(height: 24),
        Text(l.quality, style: theme.textTheme.titleSmall),
        const SizedBox(height: 8),
        SegmentedButton<CastQuality>(
          key: const Key('quality'),
          segments: [
            for (final q in CastQuality.values)
              ButtonSegment(value: q, label: Text(l.qualityName(q))),
          ],
          selected: {quality},
          showSelectedIcon: false,
          onSelectionChanged: busy
              ? null
              : (picked) =>
                    ref.read(castQualityProvider.notifier).set(picked.first),
        ),
        const SizedBox(height: 8),
        Text(l.qualityHint, style: theme.textTheme.bodySmall),
        const SizedBox(height: 8),
        SwitchListTile(
          key: const Key('sound'),
          contentPadding: EdgeInsets.zero,
          title: Text(l.sound),
          subtitle: Text(l.soundHint),
          value: ref.watch(castSoundProvider),
          onChanged: busy
              ? null
              : (on) => ref.read(castSoundProvider.notifier).set(on),
        ),
        const SizedBox(height: 8),
        const _TvCard(),
        if (error != null) ...[
          const SizedBox(height: 16),
          Text(
            l.error(error!),
            key: const Key('error'),
            style: theme.textTheme.bodyMedium?.copyWith(
              color: theme.colorScheme.error,
            ),
          ),
        ],
      ],
    );
  }
}

class _Casting extends StatelessWidget {
  const _Casting({required this.status});

  final CastStatus status;

  @override
  Widget build(BuildContext context) {
    final l = context.l10n;
    final theme = Theme.of(context);
    final tv = status.tv;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: 8),
        if (status.tvLink != null) ...[
          _TvLinkLine(status: status),
          const SizedBox(height: 16),
        ],
        Text(
          status.tvLink == null ? l.openOnTv : l.orOpenOnTv,
          style: theme.textTheme.bodyLarge,
        ),
        const SizedBox(height: 12),
        Card(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 8, 12),
            child: Row(
              children: [
                Expanded(
                  child: Directionality(
                    // An address reads left to right in every language.
                    textDirection: TextDirection.ltr,
                    child: SelectableText(
                      // What to type on the TV: without http://, which the
                      // TV's browser adds itself.
                      status.address.replaceFirst('http://', ''),
                      key: const Key('address'),
                      style: theme.textTheme.headlineSmall?.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ),
                IconButton(
                  key: const Key('copy-address'),
                  tooltip: l.copyAddress,
                  icon: const Icon(Icons.copy_outlined),
                  onPressed: () async {
                    await Clipboard.setData(
                      ClipboardData(text: status.address),
                    );
                    if (!context.mounted) return;
                    ScaffoldMessenger.of(
                      context,
                    ).showSnackBar(SnackBar(content: Text(l.addressCopied)));
                  },
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Text(
          status.viewers == 0 ? l.waitingForTv : l.tvConnected(status.viewers),
          key: const Key('viewers'),
          style: theme.textTheme.titleMedium,
        ),
        const SizedBox(height: 8),
        if (status.width != null && status.height != null)
          _Stat(
            label: l.statPicture,
            value: l.statPictureValue(
              status.width!,
              status.height!,
              status.fps,
            ),
          ),
        _Stat(
          label: l.statData,
          value: l.statDataValue((status.kbps / 1000).toStringAsFixed(1)),
        ),
        _Stat(
          key: const Key('sound-stat'),
          label: l.statSound,
          value: status.sound == CastSound.on ? l.statSoundOn : l.statSoundOff,
        ),
        if (status.sound == CastSound.unavailable)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 4),
            child: Text(
              l.soundUnavailable,
              key: const Key('sound-unavailable'),
              style: theme.textTheme.bodySmall,
            ),
          ),
        if (tv != null && tv.soundNeedsOk)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 4),
            child: Text(
              l.soundNeedsOk,
              key: const Key('sound-needs-ok'),
              style: theme.textTheme.bodyMedium?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        if (status.viewers > 0) ...[
          _Stat(
            key: const Key('delay'),
            label: l.statDelay,
            value: tv?.delayMs == null
                ? l.statMeasuring
                : l.statDelayValue(tv!.delayMs!),
          ),
          if (tv != null && tv.dropped != null && tv.stalls != null)
            _Stat(
              label: l.statSmoothness,
              value: l.statSmoothnessValue(tv.dropped!, tv.stalls!),
            ),
        ],
      ],
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({super.key, required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(child: Text(label, style: theme.textTheme.bodyMedium)),
          const SizedBox(width: 12),
          Flexible(
            child: Text(
              value,
              textAlign: TextAlign.end,
              style: theme.textTheme.bodyMedium?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The paired TV, or the way to pair one.
class _TvCard extends ConsumerWidget {
  const _TvCard();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l = context.l10n;
    final theme = Theme.of(context);
    final paired = ref.watch(pairedTvProvider).asData?.value;
    return Card(
      key: const Key('tv-card'),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(l.tvTitle, style: theme.textTheme.titleSmall),
            const SizedBox(height: 4),
            Text(
              paired == null ? l.tvNotPaired : l.tvPaired(paired.name),
              key: const Key('tv-state'),
              style: theme.textTheme.bodyMedium,
            ),
            Align(
              alignment: AlignmentDirectional.centerEnd,
              child: paired == null
                  ? TextButton.icon(
                      key: const Key('pair-tv'),
                      icon: const Icon(Icons.connected_tv),
                      label: Text(l.pairTv),
                      onPressed: () async {
                        await Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) => const PairTvPage(),
                          ),
                        );
                        ref.invalidate(pairedTvProvider);
                      },
                    )
                  : TextButton(
                      key: const Key('forget-tv'),
                      onPressed: () async {
                        await ref.read(castBridgeProvider).forgetTv();
                        ref.invalidate(pairedTvProvider);
                      },
                      child: Text(l.forgetTv),
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

/// How opening the cast on the paired TV went.
class _TvLinkLine extends ConsumerWidget {
  const _TvLinkLine({required this.status});

  final CastStatus status;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l = context.l10n;
    final theme = Theme.of(context);
    final name = status.tvName ?? 'TV';
    final link = status.tvLink!;
    final text = switch (link) {
      TvLinkState.opening => l.tvOpening(name),
      TvLinkState.open => l.tvOpened(name),
      TvLinkState.failed => l.tvFailed(name),
      TvLinkState.changed => l.tvChanged(name),
      TvLinkState.refused => l.tvRefused(name),
    };
    final trouble =
        link == TvLinkState.failed ||
        link == TvLinkState.changed ||
        link == TvLinkState.refused;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Icon(
              trouble ? Icons.tv_off_outlined : Icons.connected_tv,
              color: trouble
                  ? theme.colorScheme.error
                  : theme.colorScheme.primary,
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Text(
                text,
                key: const Key('tv-link'),
                style: theme.textTheme.titleMedium,
              ),
            ),
          ],
        ),
        if (link == TvLinkState.failed || link == TvLinkState.open)
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: TextButton(
              key: const Key('open-on-tv'),
              onPressed: () => ref.read(castBridgeProvider).openOnTv(),
              child: Text(l.tvOpenAgain),
            ),
          ),
      ],
    );
  }
}
