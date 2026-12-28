import 'dart:async';
import 'package:flutter/services.dart';

class PermissionStatus {
  final bool overlay;
  final bool notification;
  final bool audio;
  final bool batteryExempt;

  const PermissionStatus({
    required this.overlay,
    required this.notification,
    required this.audio,
    required this.batteryExempt,
  });

  factory PermissionStatus.fromMap(Map<dynamic, dynamic> map) {
    return PermissionStatus(
      overlay: map['overlay'] == true,
      notification: map['notification'] == true,
      audio: map['audio'] == true,
      batteryExempt: map['batteryExempt'] == true,
    );
  }
}

class OverlayStateEvent {
  final String event;
  final bool isOverlayRunning;
  final bool isRecording;
  final int recordingSeconds;
  final String? message;
  final String? captureType;
  final String? captureName;

  const OverlayStateEvent({
    required this.event,
    required this.isOverlayRunning,
    required this.isRecording,
    required this.recordingSeconds,
    this.message,
    this.captureType,
    this.captureName,
  });

  factory OverlayStateEvent.fromMap(Map<dynamic, dynamic> map) {
    return OverlayStateEvent(
      event: (map['event'] as String?) ?? 'state',
      isOverlayRunning: map['isOverlayRunning'] == true,
      isRecording: map['isRecording'] == true,
      recordingSeconds: (map['recordingSeconds'] as num?)?.toInt() ?? 0,
      message: map['message'] as String?,
      captureType: map['type'] as String?,
      captureName: map['name'] as String?,
    );
  }
}

class CapturedItem {
  final String uri;
  final String name;
  final int dateAdded;
  final int size;
  final String type; // "image" | "video"
  final String mimeType;

  const CapturedItem({
    required this.uri,
    required this.name,
    required this.dateAdded,
    required this.size,
    required this.type,
    required this.mimeType,
  });

  factory CapturedItem.fromMap(Map<dynamic, dynamic> map) {
    return CapturedItem(
      uri: (map['uri'] as String?) ?? '',
      name: (map['name'] as String?) ?? '',
      dateAdded: (map['dateAdded'] as num?)?.toInt() ?? 0,
      size: (map['size'] as num?)?.toInt() ?? 0,
      type: (map['type'] as String?) ?? 'image',
      mimeType: (map['mimeType'] as String?) ?? '*/*',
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

  Future<bool> requestAudioPermission() async {
    return (await _control.invokeMethod<bool>('requestAudioPermission')) ??
        false;
  }

  Future<bool> requestBatteryExemption() async {
    return (await _control.invokeMethod<bool>('requestBatteryExemption')) ??
        false;
  }

  Future<bool> openAppSettings() async {
    return (await _control.invokeMethod<bool>('openAppSettings')) ?? false;
  }

  Future<bool> openUrl(String url) async {
    return (await _control.invokeMethod<bool>('openUrl', {'url': url})) ??
        false;
  }

  Future<void> updateSettings({
    required String audioMode,
    required int iconSizeDp,
    required double iconAlpha,
    required String videoQuality,
  }) async {
    await _control.invokeMethod<bool>('updateSettings', {
      'audioMode': audioMode,
      'iconSizeDp': iconSizeDp,
      'iconAlpha': iconAlpha,
      'videoQuality': videoQuality,
    });
  }

  Future<Map<String, String>> getAiSettings() async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>(
      'getAiSettings',
    );
    return {
      'provider': (map?['provider'] as String?) ?? 'local',
      'localModelPath': (map?['localModelPath'] as String?) ?? '',
      'localModelName': (map?['localModelName'] as String?) ?? '',
      'apiKey': (map?['apiKey'] as String?) ?? '',
      'answerMode': (map?['answerMode'] as String?) ?? 'concise',
    };
  }

  Future<void> updateAiSettings({
    required String provider,
    required String apiKey,
    required String answerMode,
  }) async {
    await _control.invokeMethod<bool>('updateAiSettings', {
      'provider': provider,
      'apiKey': apiKey,
      'answerMode': answerMode,
    });
  }

  Future<Map<String, String>?> pickLocalModel() async {
    final map = await _control.invokeMethod<Map<dynamic, dynamic>>(
      'pickLocalModel',
    );
    if (map == null) return null;
    return {
      'localModelPath': (map['localModelPath'] as String?) ?? '',
      'localModelName': (map['localModelName'] as String?) ?? '',
    };
  }

  Future<bool> startOverlay({
    required String audioMode,
    required int iconSizeDp,
    required double iconAlpha,
    required String videoQuality,
  }) async {
    return (await _control.invokeMethod<bool>('startOverlay', {
          'audioMode': audioMode,
          'iconSizeDp': iconSizeDp,
          'iconAlpha': iconAlpha,
          'videoQuality': videoQuality,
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

  Future<List<CapturedItem>> listCaptures() async {
    final list = await _control.invokeMethod<List<dynamic>>('listCaptures');
    if (list == null) return [];
    return list
        .map((e) => CapturedItem.fromMap(e as Map<dynamic, dynamic>))
        .toList();
  }

  Future<bool> deleteCapture(String uri) async {
    return (await _control.invokeMethod<bool>('deleteCapture', {
          'uri': uri,
        })) ??
        false;
  }

  Future<bool> openCapture(String uri, String mimeType) async {
    return (await _control.invokeMethod<bool>('openCapture', {
          'uri': uri,
          'mimeType': mimeType,
        })) ??
        false;
  }
}
