import 'package:material_ui/material_ui.dart';
import '../core/theme/app_spacing.dart';
import '../services/overlay_bridge.dart';

/// Material 3 Home screen for controlling the floating overlay and permissions.
class HomeScreen extends StatelessWidget {
  final bool isOverlayRunning;
  final bool isRecording;
  final int recordingSeconds;
  final bool isLoading;
  final PermissionStatus permissions;
  final VoidCallback onStartOrStop;
  final VoidCallback onRequestOverlayPermission;
  final VoidCallback onRequestNotificationPermission;
  final VoidCallback onRequestAudioPermission;
  final VoidCallback onRequestBatteryExemption;

  const HomeScreen({
    super.key,
    required this.isOverlayRunning,
    required this.isRecording,
    required this.recordingSeconds,
    required this.isLoading,
    required this.permissions,
    required this.onStartOrStop,
    required this.onRequestOverlayPermission,
    required this.onRequestNotificationPermission,
    required this.onRequestAudioPermission,
    required this.onRequestBatteryExemption,
  });

  String _formatDuration(int seconds) {
    final m = (seconds ~/ 60).toString().padLeft(2, '0');
    final s = (seconds % 60).toString().padLeft(2, '0');
    return '$m:$s';
  }

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.all(AppSpacing.md),
      children: [
        _buildHeroCard(context),
        const SizedBox(height: AppSpacing.md),
        _buildPermissionsCard(context),
      ],
    );
  }

  Widget _buildHeroCard(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    final statusTitle = isRecording
        ? 'Recording in progress (${_formatDuration(recordingSeconds)})'
        : (isOverlayRunning
              ? 'Floating icon is active on screen'
              : 'Ready to start');

    final containerColor = isRecording
        ? colorScheme.errorContainer
        : (isOverlayRunning
              ? colorScheme.primaryContainer
              : colorScheme.surfaceContainerHigh);

    final onContainerColor = isRecording
        ? colorScheme.onErrorContainer
        : (isOverlayRunning
              ? colorScheme.onPrimaryContainer
              : colorScheme.onSurface);

    return Card(
      color: containerColor,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppSpacing.radiusXl),
        side: BorderSide(
          color: isRecording
              ? colorScheme.error
              : (isOverlayRunning
                    ? colorScheme.primary
                    : colorScheme.outlineVariant),
        ),
      ),
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          children: [
            Image.asset('assets/logo.png', width: 56, height: 56),
            const SizedBox(height: AppSpacing.md),
            Text(
              statusTitle,
              textAlign: TextAlign.center,
              style: textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w600,
                color: onContainerColor,
              ),
            ),
            const SizedBox(height: AppSpacing.xs),
            Text(
              'Tap Start to float the icon over your screen, then tap it to choose Screenshot or Screen Record.',
              textAlign: TextAlign.center,
              style: textTheme.bodyMedium?.copyWith(
                color: onContainerColor.withValues(alpha: 0.8),
              ),
            ),
            const SizedBox(height: AppSpacing.lg),
            FilledButton.icon(
              style: FilledButton.styleFrom(
                backgroundColor: isOverlayRunning
                    ? colorScheme.error
                    : colorScheme.primary,
                foregroundColor: isOverlayRunning
                    ? colorScheme.onError
                    : colorScheme.onPrimary,
              ),
              onPressed: isLoading ? null : onStartOrStop,
              icon: isLoading
                  ? SizedBox(
                      width: 20,
                      height: 20,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        color: colorScheme.onPrimary,
                      ),
                    )
                  : Icon(isOverlayRunning ? Icons.stop : Icons.play_arrow),
              label: Text(
                isOverlayRunning ? 'STOP OVERLAY' : 'START',
                style: textTheme.labelLarge?.copyWith(
                  fontWeight: FontWeight.bold,
                  letterSpacing: 0.8,
                  color: isOverlayRunning
                      ? colorScheme.onError
                      : colorScheme.onPrimary,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildPermissionsCard(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Permissions',
              style: textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: AppSpacing.sm),
            _permissionTile(
              context: context,
              title: 'Display over other apps',
              subtitle: 'Required so the icon can float over other apps',
              granted: permissions.overlay,
              onTap: onRequestOverlayPermission,
            ),
            const Divider(),
            _permissionTile(
              context: context,
              title: 'Notifications',
              subtitle: 'Keeps the floating overlay service running',
              granted: permissions.notification,
              onTap: onRequestNotificationPermission,
            ),
            const Divider(),
            _permissionTile(
              context: context,
              title: 'Microphone',
              subtitle: 'Required for Mic and Media+Mic recording',
              granted: permissions.audio,
              onTap: onRequestAudioPermission,
            ),
            const Divider(),
            _permissionTile(
              context: context,
              title: 'Unrestricted Battery',
              subtitle:
                  'Prevents Android from stopping the overlay in background',
              granted: permissions.batteryExempt,
              onTap: onRequestBatteryExemption,
            ),
          ],
        ),
      ),
    );
  }

  Widget _permissionTile({
    required BuildContext context,
    required String title,
    required String subtitle,
    required bool granted,
    required VoidCallback onTap,
  }) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(title, style: textTheme.bodyLarge),
      subtitle: Text(
        subtitle,
        style: textTheme.bodySmall?.copyWith(
          color: colorScheme.onSurfaceVariant,
        ),
      ),
      trailing: granted
          ? Chip(
              label: Text(
                'Granted',
                style: textTheme.labelMedium?.copyWith(
                  color: colorScheme.onSecondaryContainer,
                ),
              ),
              backgroundColor: colorScheme.secondaryContainer,
              side: BorderSide.none,
            )
          : OutlinedButton(onPressed: onTap, child: const Text('Allow')),
    );
  }
}
