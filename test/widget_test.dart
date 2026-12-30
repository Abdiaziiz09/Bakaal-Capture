import 'package:flutter_test/flutter_test.dart';
import 'package:overlay_screen_recording/main.dart';

void main() {
  testWidgets('OverlayCaptureApp renders START button and tabs', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const OverlayCaptureApp());

    expect(find.text('Bakaal Capture'), findsOneWidget);
    expect(find.text('START'), findsOneWidget);
    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Settings'), findsOneWidget);
  });
}
