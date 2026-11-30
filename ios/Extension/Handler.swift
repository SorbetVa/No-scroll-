import Foundation

/// Safari exige une classe principale ; l'extension n'échange rien avec l'application.
final class Handler: NSObject, NSExtensionRequestHandling {
    func beginRequest(with context: NSExtensionContext) {
        context.completeRequest(returningItems: nil)
    }
}
