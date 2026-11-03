import Foundation
import AVFoundation
import CoreVideo

// Locally authored H.264 clips: moving test bars, no downloaded or private media.
let output = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
try FileManager.default.createDirectory(at: output, withIntermediateDirectories: true)
func make(_ name: String, _ width: Int, _ height: Int) throws {
    let url = output.appendingPathComponent(name + ".mp4")
    if FileManager.default.fileExists(atPath: url.path) { print("Retained " + url.path); return }
    let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
    let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
        AVVideoCodecKey: AVVideoCodecType.h264,
        AVVideoWidthKey: width, AVVideoHeightKey: height,
        AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 5_000_000, AVVideoMaxKeyFrameIntervalKey: 30,
            AVVideoProfileLevelKey: AVVideoProfileLevelH264MainAutoLevel]
    ])
    input.expectsMediaDataInRealTime = false
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
        kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
        kCVPixelBufferWidthKey as String: width, kCVPixelBufferHeightKey as String: height,
        kCVPixelBufferIOSurfacePropertiesKey as String: [:]
    ])
    writer.add(input)
    guard writer.startWriting() else { throw writer.error! }
    writer.startSession(atSourceTime: .zero)
    let colors: [UInt32] = [0xff26374f, 0xff397a9d, 0xff76b3ac, 0xffd5c58b, 0xffce7968, 0xff746286]
    for frame in 0..<180 {
        while !input.isReadyForMoreMediaData { usleep(2000) }
        var buffer: CVPixelBuffer?
        CVPixelBufferPoolCreatePixelBuffer(kCFAllocatorDefault, adaptor.pixelBufferPool!, &buffer)
        let pixel = buffer!
        CVPixelBufferLockBaseAddress(pixel, [])
        let stride = CVPixelBufferGetBytesPerRow(pixel) / 4
        let data = CVPixelBufferGetBaseAddress(pixel)!.assumingMemoryBound(to: UInt32.self)
        let marker = (frame * 13) % width
        for y in 0..<height {
            for x in 0..<width {
                let border = x < 12 || y < 12 || x >= width-12 || y >= height-12
                let moving = abs(x - marker) < 8 || abs(y - (frame * 9) % height) < 5
                data[y * stride + x] = border || moving ? 0xfff2f4f8 : colors[min(5, x * 6 / width)]
            }
        }
        CVPixelBufferUnlockBaseAddress(pixel, [])
        guard adaptor.append(pixel, withPresentationTime: CMTime(value: Int64(frame), timescale: 30)) else { throw writer.error! }
    }
    input.markAsFinished()
    let completed = DispatchSemaphore(value: 0)
    writer.finishWriting { completed.signal() }
    completed.wait()
    guard writer.status == .completed else { throw writer.error! }
    print("Generated \(name): \(width)x\(height), 30fps, 6s, H.264")
}
try make("landscape-1080", 1920, 1080)
try make("portrait-1080", 1080, 1920)
