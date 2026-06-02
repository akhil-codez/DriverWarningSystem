import markdown
from fpdf import FPDF
from pathlib import Path

def convert_md_to_pdf_fpdf(md_file, pdf_file):
    # 1. Read Markdown
    with open(md_file, 'r', encoding='utf-8') as f:
        md_content = f.read()
    
    # 2. Convert to HTML
    html_content = markdown.markdown(
        md_content, 
        extensions=['tables', 'fenced_code', 'codehilite']
    )
    
    # 3. Create PDF
    class MyPDF(FPDF):
        def header(self):
            self.set_font('Helvetica', 'B', 12)
            self.set_text_color(44, 62, 80)
            self.cell(0, 10, 'Smart Road Early Warning System', border=0, ln=1, align='C')
            self.ln(5)

        def footer(self):
            self.set_y(-15)
            self.set_font('Helvetica', 'I', 8)
            self.cell(0, 10, f'Page {self.page_no()}', 0, 0, 'C')

    pdf = MyPDF()
    pdf.add_page()
    pdf.set_font('Helvetica', '', 11)
    
    # Write HTML contents
    try:
        pdf.write_html(html_content)
    except Exception as e:
        print(f"DEBUG: write_html failed: {e}. Falling back to manual text drawing.")
        # Fallback to pure text just in case HTML parsing stalls
        pdf.multi_cell(0, 10, md_content)
        
    pdf.output(pdf_file)
    print(f"✅ PDF created: {pdf_file}")

if __name__ == "__main__":
    import sys
    if len(sys.argv) == 3:
        md_file = sys.argv[1]
        pdf_file = sys.argv[2]
    else:
        md_file = "project_detailed_explanation.md"
        pdf_file = "project_detailed_explanation.pdf"
    
    convert_md_to_pdf_fpdf(md_file, pdf_file)
