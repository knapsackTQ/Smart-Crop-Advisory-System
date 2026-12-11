import java.sql.*;

public class TestMySQL {
    public static void main(String[] args) {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            Connection con = DriverManager.getConnection(
                    SmartCropAdvisory.databaseUrl(),
                    SmartCropAdvisory.databaseUser(),
                    SmartCropAdvisory.databasePassword());
            System.out.println("Connection Established Successfully!");

            Statement stmt = con.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT * FROM crop_recommendation");

            while (rs.next()) {
                String soil = rs.getString("soil_type");
                String season = rs.getString("season");
                String crop = rs.getString("crop");
                System.out.printf("Soil: %s | Season: %s | Crop: %s\n", soil, season, crop);
            }
            rs.close();
            stmt.close();
            con.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}

