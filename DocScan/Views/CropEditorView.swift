import SwiftUI

/// Drag the four corners over the original photo. The photo itself is never changed.
struct CropEditorView: View {
    let page: ScanPage
    @Environment(\.dismiss) private var dismiss
    @State private var source: UIImage?
    @State private var quad: Quad = .full
    @State private var saving = false

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                if let source {
                    let rect = fittedRect(for: source.size, in: CGRect(origin: .zero, size: geo.size).insetBy(dx: 24, dy: 24))
                    ZStack(alignment: .topLeading) {
                        Image(uiImage: source)
                            .resizable()
                            .frame(width: rect.width, height: rect.height)
                            .position(x: rect.midX, y: rect.midY)

                        QuadShape(points: quad.points.map { point($0, in: rect) })
                            .fill(Color.accentColor.opacity(0.15))
                        QuadShape(points: quad.points.map { point($0, in: rect) })
                            .stroke(Color.accentColor, lineWidth: 2.5)

                        ForEach(Quad.Corner.allCases) { corner in
                            Circle()
                                .fill(.white)
                                .overlay(Circle().stroke(Color.accentColor, lineWidth: 3))
                                .frame(width: 28, height: 28)
                                .frame(width: 44, height: 44) // touch target
                                .contentShape(Rectangle())
                                .position(point(quad[corner], in: rect))
                                .gesture(
                                    DragGesture(coordinateSpace: .named("crop"))
                                        .onChanged { value in
                                            quad[corner] = CGPoint(
                                                x: min(max((value.location.x - rect.minX) / rect.width, 0), 1),
                                                y: min(max((value.location.y - rect.minY) / rect.height, 0), 1)
                                            )
                                        }
                                )
                                .accessibilityLabel("Corner")
                        }
                    }
                    .frame(width: geo.size.width, height: geo.size.height)
                    .coordinateSpace(name: "crop")
                } else {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .background(Color(white: 0.06).ignoresSafeArea())
            .navigationTitle("Adjust corners")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarColorScheme(.dark, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Apply") {
                        Task {
                            saving = true
                            await PageService.setCrop(quad, for: page)
                            dismiss()
                        }
                    }
                    .disabled(source == nil || saving)
                }
                ToolbarItemGroup(placement: .bottomBar) {
                    Button("Auto") {
                        guard let source else { return }
                        Task {
                            let found = await Task.detached { ImageProcessor.detectQuad(in: source) }.value
                            quad = found ?? .full
                        }
                    }
                    Spacer()
                    Button("Full page") { quad = .full }
                }
            }
            .task {
                let id = page.uuid
                source = await Task.detached { ImageStore.load(ImageStore.sourceURL(id)) }.value
                quad = page.quad ?? .full
            }
        }
        .preferredColorScheme(.dark)
    }

    private func point(_ normalized: CGPoint, in rect: CGRect) -> CGPoint {
        CGPoint(x: rect.minX + normalized.x * rect.width, y: rect.minY + normalized.y * rect.height)
    }

    private func fittedRect(for size: CGSize, in bounds: CGRect) -> CGRect {
        guard size.width > 0, size.height > 0 else { return bounds }
        let scale = min(bounds.width / size.width, bounds.height / size.height)
        let fitted = CGSize(width: size.width * scale, height: size.height * scale)
        return CGRect(
            x: bounds.midX - fitted.width / 2,
            y: bounds.midY - fitted.height / 2,
            width: fitted.width,
            height: fitted.height
        )
    }
}

struct QuadShape: Shape {
    var points: [CGPoint]

    func path(in rect: CGRect) -> Path {
        var path = Path()
        guard let first = points.first else { return path }
        path.move(to: first)
        for point in points.dropFirst() { path.addLine(to: point) }
        path.closeSubpath()
        return path
    }
}
