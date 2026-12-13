INSERT INTO legal_documents
    (document_id, document_type, locale, title, intro, sections, version, created_at, updated_at)
VALUES
    ('01M9LEGAL0000000000000005', 'SELLER_TERMS', 'vi',
     'Điều khoản người bán',
     'Các điều khoản này áp dụng cho cá nhân, hộ kinh doanh và doanh nghiệp đăng ký bán hàng trên Aionn.',
     $json$[
       {"title":"Điều kiện mở cửa hàng","body":"Bạn phải hoàn tất xác minh danh tính (KYC) và được duyệt trước khi đăng ký người bán. Thông tin cửa hàng, người đại diện và mã số thuế (nếu có) phải chính xác và được cập nhật khi thay đổi. Mỗi chủ tài khoản chỉ được vận hành một cửa hàng trừ khi có thỏa thuận khác bằng văn bản."},
       {"title":"Trách nhiệm của người bán","body":"Người bán chịu trách nhiệm về tính chính xác của thông tin sản phẩm, giá bán, tồn kho, hình ảnh, nguồn gốc và tính hợp pháp của hàng hóa. Người bán phải xử lý đơn hàng đúng hạn, đóng gói phù hợp và phối hợp với đơn vị vận chuyển để giao hàng đầy đủ."},
       {"title":"Phí và thanh toán","body":"Aionn thu phí hoa hồng theo từng danh mục và công bố trước khi người bán tham gia. Doanh thu được đối soát và quyết toán theo lịch của sàn. Người bán chịu trách nhiệm kê khai và nộp các loại thuế, phí theo quy định pháp luật."},
       {"title":"Vận chuyển và đổi trả","body":"Người bán phải cấu hình kho lấy hàng với địa chỉ và mã tỉnh/quận/phường hợp lệ để đơn vị vận chuyển tính phí và in nhãn. Chính sách đổi trả áp dụng trong vòng 7 ngày kể từ khi đơn được ghi nhận hoàn tất; tiền hoàn không bao gồm phí vận chuyển."},
       {"title":"Hành vi bị cấm","body":"Nghiêm cấm bán hàng giả, hàng nhái, hàng không rõ nguồn gốc, sản phẩm vi phạm pháp luật, thao túng đánh giá, giao dịch ngoài sàn để trốn phí hoặc có hành vi gian lận, xâm phạm quyền của bên thứ ba."},
       {"title":"Tạm ngưng và chấm dứt","body":"Aionn có quyền tạm ngưng hoặc chấm dứt quyền bán hàng khi phát hiện vi phạm điều khoản, vi phạm pháp luật hoặc có rủi ro ảnh hưởng đến người mua. Người bán vẫn phải hoàn tất nghĩa vụ với các đơn hàng và khoản thanh toán còn tồn đọng."}
     ]$json$::jsonb,
     '1.0', NOW(), NOW()),
    ('01M9LEGAL0000000000000006', 'SELLER_TERMS', 'en',
     'Seller Terms',
     'These terms apply to individuals, household businesses, and companies that register to sell on Aionn.',
     $json$[
       {"title":"Opening a store","body":"You must complete and pass KYC verification before registering as a seller. Store details, legal representative information, and tax codes (where applicable) must be accurate and kept up to date. Each account may operate one store unless otherwise agreed in writing."},
       {"title":"Seller responsibilities","body":"Sellers are responsible for accurate product information, pricing, stock, images, provenance, and the legality of their goods. Sellers must fulfil orders on time, package items appropriately, and cooperate with the carrier to complete delivery."},
       {"title":"Fees and payouts","body":"Aionn charges the commission published for each category before a seller joins. Revenue is reconciled and settled on the platform schedule. Sellers are responsible for declaring and paying applicable taxes and fees under the law."},
       {"title":"Shipping and returns","body":"Sellers must configure a pickup warehouse with a valid address and province/district/ward codes so the carrier can quote and print labels. The return policy applies within 7 days of an order being marked completed; refunds exclude shipping fees."},
       {"title":"Prohibited conduct","body":"Counterfeit goods, goods of unknown origin, illegal products, review manipulation, off-platform transactions intended to avoid fees, fraud, and infringement of third-party rights are prohibited."},
       {"title":"Suspension and termination","body":"Aionn may suspend or terminate selling rights for breaches of these terms, legal violations, or risks to buyers. Sellers must still complete obligations for existing orders and outstanding payouts."}
     ]$json$::jsonb,
     '1.0', NOW(), NOW()),
    ('01M9LEGAL0000000000000007', 'RETURNS_POLICY', 'vi',
     'Chính sách đổi trả',
     'Chính sách này quy định thời hạn, điều kiện và quy trình đổi trả hàng trên Aionn.',
     $json$[
       {"title":"Thời hạn đổi trả","body":"Người mua có thể gửi yêu cầu đổi trả trong vòng 7 ngày kể từ thời điểm đơn hàng được ghi nhận hoàn tất. Yêu cầu gửi sau thời hạn này sẽ không được tiếp nhận."},
       {"title":"Điều kiện được đổi trả","body":"Sản phẩm còn nguyên tem, nhãn, bao bì và phụ kiện; chưa qua sử dụng hoặc giặt tẩy; có hình ảnh hoặc video mở hàng làm bằng chứng khi cần; và thuộc trường hợp lỗi từ người bán, giao sai hoặc hư hỏng trong vận chuyển."},
       {"title":"Trường hợp không hỗ trợ","body":"Không áp dụng cho hàng tươi sống, hàng dễ hỏng, sản phẩm đã sử dụng, đồ lót, mỹ phẩm đã mở niêm phong, hàng đặt riêng, sản phẩm số và các mặt hàng được công bố là không đổi trả tại thời điểm mua."},
       {"title":"Quy trình đổi trả","body":"Người mua tạo yêu cầu trong mục Đơn hàng, cung cấp lý do và bằng chứng. Người bán xem xét và phản hồi; nếu được duyệt, hàng được gửi trả theo hướng dẫn. Aionn hỗ trợ theo dõi và xử lý tranh chấp khi cần."},
       {"title":"Hoàn tiền","body":"Số tiền hoàn được tính theo đơn giá sản phẩm nhân với số lượng, không bao gồm phí vận chuyển. Đơn thanh toán trực tuyến được hoàn qua phương thức đã dùng; đơn COD được ghi nhận hoàn tiền theo quy trình của sàn. Không có cam kết hoàn tiền tức thì."},
       {"title":"Liên hệ hỗ trợ","body":"Nếu cần hỗ trợ về đổi trả, vui lòng liên hệ Aionn qua trang Liên hệ hoặc gửi yêu cầu trong mục Đơn hàng để được hướng dẫn."}
     ]$json$::jsonb,
     '1.0', NOW(), NOW()),
    ('01M9LEGAL0000000000000008', 'RETURNS_POLICY', 'en',
     'Returns Policy',
     'This policy sets out the return window, eligibility conditions, and process on Aionn.',
     $json$[
       {"title":"Return window","body":"Buyers may submit a return request within 7 days of the order being marked completed. Requests submitted after this window will not be accepted."},
       {"title":"Eligibility","body":"Items must retain their tags, labels, packaging, and accessories; be unused and unwashed; include unboxing photos or video where required; and qualify as seller-caused defects, wrong items, or transit damage."},
       {"title":"Non-returnable items","body":"Fresh food, perishable goods, used items, underwear, opened cosmetics, custom-made products, digital products, and items declared non-returnable at purchase are excluded."},
       {"title":"Return process","body":"Buyers create a request under Orders with a reason and evidence. The seller reviews and responds; if approved, the item is returned following the instructions. Aionn supports tracking and dispute handling when needed."},
       {"title":"Refunds","body":"The refund amount is the item unit price multiplied by quantity and excludes shipping fees. Prepaid orders are refunded through the original payment method; COD orders are recorded as refunded under the platform process. No instant refund is promised."},
       {"title":"Support","body":"For return-related help, contact Aionn through the Contact page or create a request under Orders for guidance."}
     ]$json$::jsonb,
     '1.0', NOW(), NOW())
ON CONFLICT (document_type, locale) DO NOTHING;
