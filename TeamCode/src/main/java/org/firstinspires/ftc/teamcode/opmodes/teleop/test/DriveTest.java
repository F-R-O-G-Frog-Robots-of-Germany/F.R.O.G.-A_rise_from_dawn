package org.firstinspires.ftc.teamcode.opmodes.teleop.test;

import com.pedropathing.drivetrain.DrivePowers;
import com.pedropathing.follower.ManualDrive;
import com.pedropathing.revhub.drivetrains.MecanumConfig;
import com.pedropathing.revhub.localizers.PinpointLocalizer;
import com.qualcomm.hardware.gobilda.GoBildaPinpointDriver;
import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorSimple;

import org.firstinspires.ftc.teamcode.core.pedro.Constants;

/** Drive only. Gamepad 1: left stick translates, right X turns, RT toggles field-centric drive. */
@TeleOp(name = "Drive Test", group = "Test")
public final class DriveTest extends LinearOpMode {
    private static final boolean INIT_DRIVE_MOTORS = true;
    private static final boolean INIT_PINPOINT = true;
    private static final int TELEMETRY_MS = 50;
    private static final double DEADBAND = 0.05;

    private final DcMotor[] motors = new DcMotor[4];
    private String missingMotors = "";
    private PinpointLocalizer localizer;
    private GoBildaPinpointDriver pinpoint;
    private String pinpointError;
    private boolean headless;
    private boolean waitForNeutral;

    @Override
    public void runOpMode() {
        telemetry.setMsTransmissionInterval(TELEMETRY_MS);
        try {
            if (INIT_DRIVE_MOTORS) {
                MecanumConfig c = Constants.drivetrainConfig;
                init_motor(0, c.frontLeftName.get(), c.frontLeftDirection.get());
                init_motor(1, c.frontRightName.get(), c.frontRightDirection.get());
                init_motor(2, c.backLeftName.get(), c.backLeftDirection.get());
                init_motor(3, c.backRightName.get(), c.backRightDirection.get());
            }
            init_pinpoint();
            show_telemetry(0);
            waitForStart();
            if (isStopRequested()) return;

            double startHeading = read_heading();
            gamepad1.rightTriggerWasPressed(); // Discard any press from INIT.
            long windowStart = System.nanoTime();
            int cycles = 0;
            while (opModeIsActive()) {
                if (gamepad1.rightTriggerWasPressed() && localizer != null) headless = !headless;
                double forward = stick(-gamepad1.left_stick_y);
                double strafe = stick(-gamepad1.left_stick_x);
                double turn = stick(-gamepad1.right_stick_x);
                if (headless) {
                    double heading = read_heading();
                    if (localizer == null) {
                        // Never switch frames under a held stick after a sensor failure.
                        headless = false;
                        waitForNeutral = true;
                    } else {
                        DrivePowers drive = ManualDrive.fieldCentric(forward, strafe, turn, heading - startHeading);
                        forward = drive.forward();
                        strafe = drive.strafe();
                    }
                }
                if (forward == 0 && strafe == 0 && turn == 0) waitForNeutral = false;
                if (waitForNeutral) drive(0, 0, 0);
                else drive(forward, strafe, turn);

                cycles++;
                long now = System.nanoTime();
                long elapsed = now - windowStart;
                if (elapsed >= TELEMETRY_MS * 1_000_000L) {
                    show_telemetry(cycles * 1e9 / elapsed);
                    cycles = 0;
                    windowStart = now;
                }
            }
        } finally {
            for (DcMotor motor : motors) {
                if (motor == null) continue;
                try {
                    motor.setPower(0);
                } catch (RuntimeException failure) {
                    telemetry.log().add("Drive stop failed: %s", failure.getMessage());
                }
            }
        }
    }

    private void init_motor(int index, String name, DcMotorSimple.Direction direction) {
        try {
            DcMotor motor = hardwareMap.tryGet(DcMotor.class, name);
            if (motor != null) {
                motor.setPower(0);
                motor.setDirection(direction);
                motor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
                motor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.BRAKE);
                motors[index] = motor;
                return;
            }
        } catch (RuntimeException failure) {
            telemetry.log().add("%s: %s", name, failure.getMessage());
        }
        missingMotors += name + " ";
    }

    private void init_pinpoint() {
        try {
            if (INIT_PINPOINT) localizer = Constants.create_optional_pinpoint_localizer(hardwareMap);
            if (localizer == null) {
                pinpointError = INIT_PINPOINT ? "not found" : "disabled";
                return;
            }
            pinpoint = hardwareMap.get(GoBildaPinpointDriver.class, Constants.localizerConfig.name.get());
        } catch (RuntimeException failure) {
            localizer = null;
            pinpointError = failure.toString();
        }
    }

    private double read_heading() {
        if (localizer == null) return 0;
        try {
            localizer.update();
            double heading = localizer.pose().heading();
            if (pinpoint.getDeviceStatus() != GoBildaPinpointDriver.DeviceStatus.READY) {
                pinpointError = pinpoint.getDeviceStatus().toString();
            } else if (!Double.isFinite(heading)) {
                pinpointError = "invalid heading";
            } else {
                return heading;
            }
        } catch (RuntimeException failure) {
            pinpointError = failure.toString();
        }
        localizer = null;
        return 0;
    }

    private static double stick(double value) {
        return Math.abs(value) < DEADBAND ? 0
                : Math.copySign((Math.abs(value) - DEADBAND) / (1 - DEADBAND), value);
    }

    private void drive(double forward, double strafe, double turn) {
        double scale = Math.max(1, Math.abs(forward) + Math.abs(strafe) + Math.abs(turn));
        if (motors[0] != null) motors[0].setPower((forward - strafe - turn) / scale);
        if (motors[1] != null) motors[1].setPower((forward + strafe + turn) / scale);
        if (motors[2] != null) motors[2].setPower((forward + strafe - turn) / scale);
        if (motors[3] != null) motors[3].setPower((forward - strafe + turn) / scale);
    }

    private void show_telemetry(double hz) {
        telemetry.addData("Headless (G1 RT)", headless ? "ON" : "OFF");
        telemetry.addData("Loop", "%.1f Hz", hz);
        telemetry.addData("Drive motors", !INIT_DRIVE_MOTORS ? "disabled"
                : missingMotors.isEmpty() ? "READY" : "Unavailable: " + missingMotors);
        telemetry.addData("Pinpoint", pinpointError == null ? pinpoint.getDeviceStatus().toString()
                : "ERROR: " + pinpointError + " (Headless unavailable)");
        if (waitForNeutral) telemetry.addLine("Center sticks to resume robot-centric drive");
        telemetry.update();
    }
}
