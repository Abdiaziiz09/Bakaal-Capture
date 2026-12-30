import 'dart:async';
import 'package:flutter/services.dart';

class PermissionStatus {
  final bool overlay;
  final bool notification;
  final bool batteryExempt;

  const PermissionStatus({
    required this.overlay,
    required this.notification,
    required this.batteryExempt,
  });

  factory PermissionStatus.fromMap(Map<dynamic, dynamic> map) {
    return PermissionStatus(
      overlay: map['overlay'] == true,
      notification: map['notification'] == true,
      batteryExempt: map['batteryExempt'] == true,
    );
  }
}

class OverlayStateEvent {
  final String event;
  final bool isOverlayRunning;
  final String? message;

  const OverlayStateEvent({
    required this.event,
    required this.isOverlayRunning,
    this.message,
  });

  factory OverlayStateEvent.fromMap(Map<dynamic, dynamic> map) {
    return OverlayStateEvent(
      event: (map['event'] as String?) ?? 'state',
      isOverlayRunning: map['isOverlayRunning'] == true,
      message: map['message'] as String?,
    );
  }
}

class OverlayBridge {
  static const MethodChannel _control = MethodChannel(
    'com.example.overlay_screen_recording/control',
  );
  static const EventChannel _events = EventChannel(
    'com.example.overlay_screen_recording/events',
  );

  Stream<OverlayStateEvent> get events => _events.receiveBroadcastStream().map(
    (dynamic event) => OverlayStateEvent.fromMap(event as Map<dynamic, dynamic>),
  );

  Future<PermissionStatus> checkPermissions() async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>(
      'checkPermissions',
    );
    return PermissionStatus.fromMap(map ?? const {});
  }

  Future<bool> requestOverlayPermission() async {
    return (await _control.invokeMethod<bool>('requestOverlayPermission')) ??
        false;
  }

  Future<bool> requestNotificationPermission() async {
    return (await _control.invokeMethod<bool>(
          'requestNotificationPermission',
        )) ??
        false;
  }

  Future<bool> requestBatteryExemption() async {
    return (await _control.invokeMethod<bool>('requestBatteryExemption')) ??
        false;
  }

  Future<bool> openUrl(String url) async {
    return (await _control.invokeMethod<bool>('openUrl', {'url': url})) ??
        false;
  }

  Future<void> updateSettings({
    required int iconSizeDp,
    required double iconAlpha,
    required double answerFontSize,
    required double answerCardAlpha,
  }) async {
    await _control.invokeMethod<bool>('updateSettings', {
      'iconSizeDp': iconSizeDp,
      'iconAlpha': iconAlpha,
      'answerFontSize': answerFontSize,
      'answerCardAlpha': answerCardAlpha,
    });
  }

  Future<Map<String, dynamic>> getAiSettings() async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>(
      'getAiSettings',
    );
    return {
      'apiKey': (map?['apiKey'] as String?) ?? '',
      'answerMode': (map?['answerMode'] as String?) ?? 'concise',
      'answerLanguage': (map?['answerLanguage'] as String?) ?? 'English',
      'answerFontSize': (map?['answerFontSize'] as num?)?.toDouble() ?? 14.0,
      'answerCardAlpha': (map?['answerCardAlpha'] as num?)?.toDouble() ?? 0.94,
    };
  }

  Future<void> updateAiSettings({
    required String apiKey,
    required String answerMode,
    required String answerLanguage,
  }) async {
    await _control.invokeMethod<bool>('updateAiSettings', {
      'apiKey': apiKey,
      'answerMode': answerMode,
      'answerLanguage': answerLanguage,
    });
  }

  Future<Map<String, dynamic>> testApiKey(String apiKey) async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>(
      'testApiKey',
      {'apiKey': apiKey},
    );
    return {
      'ok': map?['ok'] == true,
      'message': (map?['message'] as String?) ?? 'Unknown response',
    };
  }

  Future<bool> startOverlay({
    required int iconSizeDp,
    required double iconAlpha,
  }) async {
    return (await _control.invokeMethod<bool>('startOverlay', {
          'iconSizeDp': iconSizeDp,
          'iconAlpha': iconAlpha,
        })) ??
        false;
  }

  Future<bool> stopOverlay() async {
    return (await _control.invokeMethod<bool>('stopOverlay')) ?? false;
  }

  Future<OverlayStateEvent> getState() async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>('getState');
    return OverlayStateEvent.fromMap(map ?? const {});
  }
}
