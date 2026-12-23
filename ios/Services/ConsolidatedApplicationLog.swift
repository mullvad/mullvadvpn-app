// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Foundation
import MullvadLogging

public class ConsolidatedApplicationLog: TextOutputStreamable, @unchecked Sendable {
    let kLogDelimiter = "===================="
    let kRedactedPlaceholder = "[REDACTED]"

    public typealias Metadata = KeyValuePairs<MetadataKey, String>
    private let bufferSize: UInt64
    private let redactionPolicy = RedactionPolicy()

    public enum MetadataKey: String {
        case id, os
        case productVersion = "mullvad-product-version"
    }

    struct LogAttachment {
        let label: String
        let content: String
    }

    let redactor: LogRedacting?
    public let metadata: Metadata

    private let logQueue = DispatchQueue(label: "com.mullvad.consolidation.logs.queue")
    private var logs: [LogAttachment] = []

    public init(
        redactor: LogRedacting? = nil,
        bufferSize: UInt64
    ) {
        metadata = Self.makeMetadata()
        self.redactor = redactor
        self.bufferSize = bufferSize
    }

    public func addLogFiles(fileURLs: [URL], completion: (@Sendable () -> Void)? = nil) {
        logQueue.async(flags: .barrier) {
            for fileURL in fileURLs {
                self.addSingleLogFile(fileURL)
            }
            DispatchQueue.main.async {
                completion?()
            }
        }
    }

    public var string: String {
        var logsCopy: [LogAttachment] = []
        var metadataCopy: Metadata = [:]
        logQueue.sync {
            logsCopy = logs
            metadataCopy = metadata
        }
        guard !logsCopy.isEmpty else { return "" }
        return formatLog(logs: logsCopy, metadata: metadataCopy)
    }

    public func write(to stream: inout some TextOutputStream) {
        var logsCopy: [LogAttachment] = []
        var metadataCopy: Metadata = [:]
        logQueue.sync {
            logsCopy = logs
            metadataCopy = metadata
        }
        let localOutput = formatLog(logs: logsCopy, metadata: metadataCopy)
        stream.write(localOutput)
    }

    private func formatLog(logs: [LogAttachment], metadata: Metadata) -> String {
        var result = "System information:\n"
        for (key, value) in metadata {
            result += "\(key.rawValue): \(value)\n"
        }
        result += "\n"
        for attachment in logs {
            result += "\(kLogDelimiter)\n"
            result += "\(attachment.label)\n"
            result += "\(kLogDelimiter)\n"
            result += "\(attachment.content)\n\n"
        }
        return result
    }

    private func addSingleLogFile(_ fileURL: URL) {
        guard fileURL.isFileURL else {
            logs.append(
                LogAttachment(
                    label: fileURL.lastPathComponent,
                    content:
                        "Invalid log file URL: \(fileURL.lastPathComponent))."
                ))
            return
        }

        if let lossyString = readFileLossy(path: fileURL.path, maxBytes: bufferSize) {
            // The log entries are redacted at runtime with the new format, while legacy log entries are redacted here.
            logs.append(
                LogAttachment(
                    label: fileURL.lastPathComponent,
                    content: redactionPolicy.shouldRedact(content: lossyString)
                        ? redact(string: lossyString) : lossyString))
        } else {
            logs.append(
                LogAttachment(
                    label: fileURL.lastPathComponent,
                    content: "Log file does not exist: \(fileURL.lastPathComponent)."
                ))
        }
    }

    private static func makeMetadata() -> Metadata {
        let osVersion = ProcessInfo.processInfo.operatingSystemVersion
        let osVersionString =
            "iOS \(osVersion.majorVersion).\(osVersion.minorVersion).\(osVersion.patchVersion)"

        return [
            .id: UUID().uuidString,
            .productVersion: Bundle.main.productVersion,
            .os: osVersionString,
        ]
    }

    private func readFileLossy(path: String, maxBytes: UInt64) -> String? {
        guard let fileHandle = FileHandle(forReadingAtPath: path) else {
            return nil
        }

        let endOfFileOffset = fileHandle.seekToEndOfFile()
        if endOfFileOffset > maxBytes {
            fileHandle.seek(toFileOffset: endOfFileOffset - maxBytes)
        } else {
            fileHandle.seek(toFileOffset: 0)
        }

        let replacementCharacter = Character(UTF8.decode(UTF8.encodedReplacementCharacter))
        if let data = try? fileHandle.read(upToCount: Int(bufferSize)),
            let lossyString = String(bytes: data, encoding: .utf8)
        {
            let resultString = lossyString.drop { ch in
                // Drop leading replacement characters produced when decoding data
                ch == replacementCharacter
            }
            return String(resultString)
        } else {
            return nil
        }
    }

    private func redact(string: String) -> String {
        // Apply full redaction (IPs, accounts, container paths) for backward compatibility
        // with logs from previous releases that didn't have on-the-fly redaction.
        // Double-redacting already-redacted text is a no-op.
        redactor?.redact(string) ?? string
    }
}
