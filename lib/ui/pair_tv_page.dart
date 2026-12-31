import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../app/cast.dart';
import '../l10n/l10n.dart';

/// Finds LG TVs on the Wi-Fi and pairs with one. The TV asks on screen
/// whether to allow the phone; after that, casting opens on it by itself.
class PairTvPage extends ConsumerStatefulWidget {
  const PairTvPage({super.key});

  @override
  ConsumerState<PairTvPage> createState() => _PairTvPageState();
}

class _PairTvPageState extends ConsumerState<PairTvPage> {
  final _address = TextEditingController();

  bool _searching = false;
  List<FoundTv>? _found;

  /// The TV being paired, while it is.
  FoundTv? _pairing;
  bool _prompted = false;
  PairingError? _error;
  PairedTv? _done;

  @override
  void initState() {
    super.initState();
    _search();
  }

  @override
  void dispose() {
    _address.dispose();
    super.dispose();
  }

  Future<void> _search() async {
    setState(() {
      _searching = true;
      _error = null;
    });
    List<FoundTv> found;
    try {
      found = await ref.read(castBridgeProvider).findTvs();
    } on PlatformException {
      found = const [];
    }
    if (!mounted) return;
    setState(() {
      _searching = false;
      _found = found;
    });
  }

  Future<void> _pair(FoundTv tv) async {
    setState(() {
      _pairing = tv;
      _prompted = false;
      _error = null;
      _done = null;
    });
    try {
      final paired = await ref
          .read(castBridgeProvider)
          .pairTv(
            tv,
            onPrompt: () {
              if (mounted) setState(() => _prompted = true);
            },
          );
      if (!mounted) return;
      setState(() {
        _pairing = null;
        _done = paired;
      });
    } on PairingException catch (e) {
      if (!mounted) return;
      setState(() {
        _pairing = null;
        _error = e.error;
      });
    }
  }

  void _pairByAddress() {
    final host = _address.text.trim();
    if (host.isEmpty) return;
    _pair(FoundTv(id: 'address:$host', name: 'LG TV', host: host));
  }

  @override
  Widget build(BuildContext context) {
    final l = context.l10n;
    final theme = Theme.of(context);
    final pairing = _pairing;
    final done = _done;
    final error = _error;
    return Scaffold(
      appBar: AppBar(title: Text(l.pairTitle)),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
          children: [
            if (done != null) ...[
              const SizedBox(height: 16),
              Icon(
                Icons.check_circle_outline,
                size: 64,
                color: theme.colorScheme.primary,
              ),
              const SizedBox(height: 12),
              Text(
                l.pairDone(done.name),
                key: const Key('pair-done'),
                textAlign: TextAlign.center,
                style: theme.textTheme.titleMedium,
              ),
              const SizedBox(height: 16),
              FilledButton(
                key: const Key('pair-close'),
                onPressed: () => Navigator.of(context).pop(),
                child: Text(MaterialLocalizations.of(context).okButtonLabel),
              ),
            ] else if (pairing != null) ...[
              const SizedBox(height: 24),
              const Center(child: CircularProgressIndicator()),
              const SizedBox(height: 16),
              Text(
                _prompted ? l.pairAccept : l.pairWaiting(pairing.name),
                key: const Key('pair-waiting'),
                textAlign: TextAlign.center,
                style: theme.textTheme.titleMedium,
              ),
            ] else ...[
              Text(l.pairIntro, style: theme.textTheme.bodyLarge),
              if (error != null) ...[
                const SizedBox(height: 12),
                Text(
                  switch (error) {
                    PairingError.refused => l.pairRefused,
                    PairingError.timeout => l.pairTimeout,
                    PairingError.network => l.pairNetwork,
                    PairingError.address => l.pairAddress,
                  },
                  key: const Key('pair-error'),
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: theme.colorScheme.error,
                  ),
                ),
              ],
              const SizedBox(height: 16),
              if (_searching)
                Row(
                  key: const Key('pair-searching'),
                  children: [
                    const SizedBox.square(
                      dimension: 20,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    ),
                    const SizedBox(width: 12),
                    Expanded(child: Text(l.pairSearching)),
                  ],
                )
              else ...[
                if (_found != null && _found!.isEmpty)
                  Text(l.pairNoneFound, key: const Key('pair-none')),
                for (final (i, tv) in (_found ?? const <FoundTv>[]).indexed)
                  Card(
                    child: ListTile(
                      key: Key('found-tv-$i'),
                      leading: const Icon(Icons.tv),
                      title: Text(tv.name),
                      subtitle: Directionality(
                        textDirection: TextDirection.ltr,
                        child: Text(tv.host),
                      ),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => _pair(tv),
                    ),
                  ),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton.icon(
                    key: const Key('search-again'),
                    onPressed: _search,
                    icon: const Icon(Icons.refresh),
                    label: Text(l.pairSearchAgain),
                  ),
                ),
              ],
              const SizedBox(height: 24),
              Text(l.pairByAddress, style: theme.textTheme.titleSmall),
              const SizedBox(height: 8),
              Directionality(
                textDirection: TextDirection.ltr,
                child: TextField(
                  key: const Key('tv-address'),
                  controller: _address,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  inputFormatters: [
                    FilteringTextInputFormatter.allow(RegExp(r'[0-9.]')),
                  ],
                  decoration: InputDecoration(
                    hintText: '192.168.1.30',
                    helperText: l.pairAddressHint,
                    helperMaxLines: 2,
                  ),
                  onSubmitted: (_) => _pairByAddress(),
                ),
              ),
              const SizedBox(height: 12),
              FilledButton(
                key: const Key('pair-address'),
                onPressed: _pairByAddress,
                child: Text(l.pairAddressButton),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
