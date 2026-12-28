import 'package:material_ui/material_ui.dart';
import '../core/theme/app_spacing.dart';
import '../services/overlay_bridge.dart';

/// Material 3 Gallery screen displaying captured screenshots and recordings.
class GalleryScreen extends StatelessWidget {
  final List<CapturedItem> captures;
  final void Function(CapturedItem item) onOpen;
  final void Function(CapturedItem item) onDelete;

  const GalleryScreen({
    super.key,
    required this.captures,
    required this.onOpen,
    required this.onDelete,
  });

  String _formatBytes(int bytes) {
    if (bytes < 1024) return '$bytes B';
    if (bytes < 1024 * 1024) return '${(bytes / 1024).toStringAsFixed(1)} KB';
    return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
  }

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    if (captures.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(
                Icons.photo_library_outlined,
                size: 48,
                color: colorScheme.onSurfaceVariant,
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                'No screenshots or recordings yet',
                textAlign: TextAlign.center,
                style: textTheme.titleMedium,
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(
                'Tap START to begin!',
                textAlign: TextAlign.center,
                style: textTheme.bodyMedium?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
        ),
      );
    }

    return ListView.separated(
      padding: const EdgeInsets.all(AppSpacing.md),
      itemCount: captures.length,
      separatorBuilder: (_, _) => const SizedBox(height: AppSpacing.sm),
      itemBuilder: (context, index) {
        final item = captures[index];
        final isVideo = item.type == 'video';
        return Card(
          child: ListTile(
            leading: CircleAvatar(
              backgroundColor: isVideo
                  ? colorScheme.errorContainer
                  : colorScheme.primaryContainer,
              foregroundColor: isVideo
                  ? colorScheme.onErrorContainer
                  : colorScheme.onPrimaryContainer,
              child: Icon(isVideo ? Icons.videocam : Icons.image),
            ),
            title: Text(
              item.name,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
            subtitle: Text(_formatBytes(item.size)),
            onTap: () => onOpen(item),
            trailing: IconButton(
              icon: Icon(Icons.delete_outline, color: colorScheme.error),
              onPressed: () => onDelete(item),
            ),
          ),
        );
      },
    );
  }
}
