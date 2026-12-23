// Draws the launcher icons from the suite's brand mark, the same one the
// app shows in "Other Zero-Trust apps". Run it again when the mark changes:
//   flutter test tool/launcher_icon_test.dart
import 'package:flutter_test/flutter_test.dart';
import 'package:zero_trust_core/zero_trust_core.dart';
import 'package:zerotrust_cast/app/cast_config.dart';

void main() {
  testWidgets('launcher icons', (tester) async {
    await tester.runAsync(() => ZtLauncherIcons.write(castSuiteApp));
  });
}
