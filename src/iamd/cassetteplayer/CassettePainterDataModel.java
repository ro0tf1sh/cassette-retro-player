package iamd.cassetteplayer;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;

import iamd.cassetteplayer.Cassette.Side;
import iamd.ui.ScopedAffineTransform;

public class CassettePainterDataModel
{
    private Font detailsFont = new Font("Arial", Font.BOLD, 12);
    private Font sideFont = new Font("Arial", Font.BOLD, 50);
    private Font font1 = new Font("Segoe Print", Font.BOLD, 20);
    private Font font2 = new Font("Segoe Print", Font.PLAIN, 18);

    private Color caseColor = new Color(0xfdfd96);
    private Color spoolColor = Color.LIGHT_GRAY;
    private Color labelColor = Color.yellow;
    private Color textColor = Color.black;
    
    final private Side side;
    
    public String headerLine, bodyText;
    public String qualityBitRate;
    public String qualityStereo;
    
    public CassettePainterDataModel(Side side)
    {
        this.side = side;
    }
    
    public Color getLateralColor()
    {
        return this.caseColor.darker();
    }

    public Color getCaseColor()
    {
        return this.caseColor;
    }

    public void setCaseColor(Color color)
    {
        this.caseColor = color;
    }

    public Color getTrapezoidColor()
    {
        return this.caseColor.darker();
    }

    public Color getSpoolColor()
    {
        return this.spoolColor;
    }

    public void setSpoolColor(Color color)
    {
        this.spoolColor = color;
    }

    public Color getLabelColor()
    {
        return this.labelColor;
    }

    public void setLabelColor(Color color)
    {
        this.labelColor = color;
    }

    public Color getTextColor()
    {
        return this.textColor;
    }

    public void setTextColor(Color color)
    {
        this.textColor = color;
    }

    public void paintLabel(Graphics2D g2, AffineTransform tx2, double w, double h)
    {
        g2.setColor(this.labelColor);
        g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(0, 0, w, h, 32, 32)));
        
        g2.setColor(this.labelColor.darker().darker());
        g2.fill(tx2.createTransformedShape(new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 32, 32)));

        g2.setColor(this.labelColor);
        g2.fill(tx2.createTransformedShape(new Rectangle2D.Double(0, 20, w, 80)));
        
        g2.setColor(this.textColor);
        
        int lateralDecentering = 8;
        
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate((100 - lateralDecentering) * w / 100, 60 * h / 100);
            g2.setFont(sideFont);
            
            FontMetrics fm = g2.getFontMetrics(sideFont);
            
            g2.drawString(side.name(), - fm.stringWidth(side.name()) / 2, 0);
        }
        
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate(lateralDecentering * w / 100, 51 * h / 100);
            g2.setFont(detailsFont);
            
            FontMetrics fm = g2.getFontMetrics(detailsFont);
            
            String[] messages = new String[] { qualityStereo, qualityBitRate };
            
            int i = 0;
            
            for (String line : messages)
            {
                if (line != null)
                    g2.drawString(line, - fm.stringWidth(line) / 2, 20 * i);
                
                i ++;
            }
        }
        
        try (ScopedAffineTransform sat = new ScopedAffineTransform(g2))
        {
            g2.transform(tx2);
            g2.translate(w / 2, 0);
            
            int maxStringWidth = (int) (.95 * w);
            
            if (this.headerLine != null)
            {
                g2.setFont(font1);
                
                FontMetrics fm = g2.getFontMetrics(font1);
                
                String printLine = trimStringWidth(maxStringWidth, 1, fm, this.headerLine).get(0);
                
                if (printLine != null)
                    g2.drawString(printLine, (int) - fm.stringWidth(printLine) / 2, 40);
            }
            
            if (this.bodyText != null)
            {
                g2.setFont(font2);
                
                FontMetrics fm = g2.getFontMetrics(font2);
                
                int row = 0;
                
                for (String line : trimStringWidth(maxStringWidth, 2, fm, this.bodyText))
                {
                    g2.drawString(line, (int) - fm.stringWidth(line) / 2, 65 + 25 * row);
                    
                    row ++;
                }
            }
        }
    }

    static private ArrayList<String> trimStringWidth(int maxWidth, int numRows, FontMetrics fm, String text)
    {
        String firstLine = text;
        
        if (fm.stringWidth(firstLine) > maxWidth)
        {
            if (numRows <= 1)
            {
                for (int i = firstLine.length() - 1; 
                    canBeBroken(firstLine.charAt(i)) || fm.stringWidth(firstLine.trim() + "...") > maxWidth; i --)
                {
                    firstLine = firstLine.substring(0, i);
                }
                
                firstLine = firstLine.trim() + "...";
            }
            else
            {
                String remainingText = "";
                
                for (int i = firstLine.length() - 1; 
                    canBeBroken(firstLine.charAt(i)) || fm.stringWidth(firstLine.trim()) > maxWidth; 
                    i --)
                {
                    remainingText = firstLine.substring(i) + remainingText;

                    firstLine = firstLine.substring(0, i);
                }
                
                firstLine = firstLine.trim();
                ArrayList<String> restOfLines = trimStringWidth(maxWidth, numRows - 1, fm, remainingText);
                restOfLines.add(0, firstLine);
                return restOfLines;
            }
        }
        
        ArrayList<String> lines = new ArrayList<String>();
        lines.add(firstLine);
        return lines;
    }

    private static boolean canBeBroken(char c)
    {
        return Character.isAlphabetic(c) || c == '\'';
    }
}
