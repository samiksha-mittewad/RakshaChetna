import 'package:flutter/material.dart';
import 'package:flutter_animate/flutter_animate.dart';

import '../core/app_colors.dart';

/// One-tap SOS button. A soft ring pulses behind it so it is easy to find.
/// The pulse is switched off when the phone's "reduce motion" setting is on.
class SosButton extends StatelessWidget {
  const SosButton({
    super.key,
    required this.onPressed,
    this.size = 132,
  });

  final VoidCallback onPressed;
  final double size;

  @override
  Widget build(BuildContext context) {
    final bool reduceMotion = MediaQuery.disableAnimationsOf(context);

    Widget ring = Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: AppColors.riskCritical.withValues(alpha: 0.28),
      ),
    );

    if (!reduceMotion) {
      ring = ring
          .animate(onPlay: (controller) => controller.repeat())
          .scale(
            begin: const Offset(1, 1),
            end: const Offset(1.5, 1.5),
            duration: 1800.ms,
            curve: Curves.easeOut,
          )
          .fadeOut(duration: 1800.ms, curve: Curves.easeOut);
    }

    return Semantics(
      button: true,
      label: 'Send emergency SOS',
      excludeSemantics: true,
      child: SizedBox(
        width: size * 1.6,
        height: size * 1.6,
        child: Stack(
          alignment: Alignment.center,
          children: [
            ring,
            Material(
              color: AppColors.riskCritical,
              shape: const CircleBorder(),
              elevation: 6,
              shadowColor: AppColors.riskCritical.withValues(alpha: 0.5),
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: onPressed,
                child: SizedBox(
                  width: size,
                  height: size,
                  child: const Center(
                    child: Text(
                      'SOS',
                      style: TextStyle(
                        color: Colors.white,
                        fontSize: 30,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 1.5,
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
